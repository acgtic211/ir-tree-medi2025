package org.ual.spatiotextualindex.irtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import org.ual.documentindex.IDocumentIndex;
import org.ual.documentindex.SimilarityType;
import org.ual.query.Query;
import org.ual.querytype.AggregateSKNNQuery;
import org.ual.querytype.SKJoinQuery;
import org.ual.querytype.SKNNQuery;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtree.RTree;
import org.ual.spatialindex.rtreebase.Node;
import org.ual.spatialindex.spatialindex.*;
import org.ual.spatialindex.spatialindex.Cost;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;

import java.util.*;

/**
 * Base class for IR-Tree implementations that combines spatial indexing (R-tree) with
 * textual indexing capabilities. The IR-tree extends the R-tree structure by incorporating
 * inverted files at each node to enable efficient processing of both spatial and keyword-based
 * queries.
 *
 * <p>This class provides core functionality for:
 * <ul>
 *   <li>Spatial indexing through R-tree structure inheritance
 *   <li>Textual indexing through inverted file integration
 *   <li>Combined spatio-textual query processing
 *   <li>Support for boolean and ranking-based keyword search
 *   <li>Various query types including Boolean Range, Boolean KNN, Top-k KNN, GNNK, and SGNNK
 * </ul>
 *
 * <p>The IR-Tree structure maintains inverted files at each node level, allowing efficient
 * pruning based on both spatial proximity and keyword relevance simultaneously. This enables
 * faster query processing compared to sequential filtering approaches.
 *
 * @see RTree
 * @see ISpatioTextualIndex
 * @see IDocumentIndex
 */
public abstract class AbstractIRTree extends RTree implements ISpatioTextualIndex {
    private static final Logger logger = LogManager.getLogger(AbstractIRTree.class);

    private static final int DEFAULT_NUMBER_CLUSTERS = 0;
    private static final double DEFAULT_BETA_AREA = 0.1;

    protected final int numberOfClusters;

    /**
     * Constructs an IRTreeBase instance with the specified properties, storage manager, and dataset parameters.
     * This base constructor initializes the IR-tree infrastructure by setting up both the spatial (R-tree)
     * and textual indexing components.
     *
     * @param propertySet The set of properties defining the configuration of the IR-tree, including:
     *                   - NumberOfClusters: Number of text clusters (default: 0)
     *                   - BetaArea: Area coefficient for node splitting (default: 0.1)
     * @param storageManager The storage manager responsible for handling persistent storage operations
     *                      and managing the tree's node data on disk.
     * @param datasetParameters Parameters describing the dataset characteristics, including:
     *                         - Dimension bounds
     *                         - Maximum distances
     *                         - Statistical information
     * @throws IllegalArgumentException if the NumberOfClusters property is negative
     */
    public AbstractIRTree(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);

        this.numberOfClusters = this.getIntegerProperty(propertySet, "NumberOfClusters", i -> i >= 0,
                "Property NumberOfClusters must be >= 0");
    }


    /**
     * Registers default values for properties specific to the IR-tree implementation.
     * This method is called during initialization to set up class-specific defaults
     * like NumberOfClusters and BetaArea that extend the base R-tree properties.
     *
     * @see #defaultValues
     * @see RTree#registerSubclassDefaultValues()
     */
    @Override
    protected void registerSubclassDefaultValues() {
        super.registerSubclassDefaultValues();

        // Register defaults for properties specific to this SubClass
        defaultValues.put("NumberOfClusters", DEFAULT_NUMBER_CLUSTERS);
        defaultValues.put("BetaArea", DEFAULT_BETA_AREA);

        // Example: Subclass might intentionally override a base default, if allowed by design.
        // defaultValues.put("Tolerance", 0.05); // Overriding base default for "Tolerance"

        logger.debug("SubClass specific default values registered.");
    }


    //==========================================================================================
    //====================================== Query methods =====================================
    //==========================================================================================

    //==========================================================================================
    //================================== GNNK and SGNNK Queries ================================
    //==========================================================================================

    /**
     * Performs a Group Nearest Neighbor with Keywords (GNNK) query using a baseline approach.
     * This algorithm finds top-k objects that minimize the aggregate distance to a group of queries,
     * considering both spatial proximity and textual relevance.
     *
     * <p>The implementation uses a best-first traversal strategy where:
     * <ul>
     *   <li>Nodes are processed in order of increasing aggregate cost</li>
     *   <li>A candidate set of k best results is maintained</li>
     *   <li>Pruning occurs when node costs exceed the kth best result</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param gnnkQuery Query object containing multiple sub-queries and aggregation method
     * @param topk Number of results to return
     * @return List of results sorted by ascending aggregate cost (best matches first)
     */
    @Override
    public List<AggregateSKNNQuery.Result> gnnkBaseline(IDocumentIndex invertedFile, AggregateSKNNQuery gnnkQuery, int topk) {
        // Processing queue for the tree traversal (priority queue for best-first)
        PriorityQueue<NNEntry> searchQueue = new PriorityQueue<>(Comparator.comparingDouble(e -> e.cost.getCombinedCost()));
        NNEntry rootEntry = new NNEntry(new RtreeEntry(rootID, false), new Cost(0, 0, 0));
        searchQueue.add(rootEntry);

        // Priority queue to maintain the k best objects found so far (highest cost at top)
        PriorityQueue<AggregateSKNNQuery.Result> candidateResults =
                new PriorityQueue<>(topk, new WorstFirstNNEntryComparator());

        // Initialize with dummy objects having maximum cost
        for (int i = 0; i < topk; i++) {
            candidateResults.add(new AggregateSKNNQuery.Result(-1, new Cost(0, 0, Double.MAX_VALUE)));
        }

        // Threshold for pruning - initially set to maximum
        double pruningThreshold = Double.MAX_VALUE;

        while (!searchQueue.isEmpty()) {
            NNEntry currentEntry = searchQueue.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) currentEntry.entry;

            // Early pruning: skip if cost exceeds current kth best result
            if (currentEntry.cost.getCombinedCost() > pruningThreshold) {
                continue;
            }

            Node currentNode = readNode(rTreeEntry.getIdentifier());
            numOfVisitedNodes++;

            // Calculate cost for all queries against all children of current node
            HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, gnnkQuery.queries, currentNode);

            // Process each child node entry using the new TreeMap structure
            int childIndex = 0;
            for (Map.Entry<Integer, NodeEntry> nodeEntryPair : currentNode.getNodeEntries().entrySet()) {
                Integer entryId = nodeEntryPair.getKey();
                NodeEntry nodeEntry = nodeEntryPair.getValue();

                // Get costs using child index, not entryId
                List<Cost> queryCostsForChild = childCosts.get(childIndex);
                if (queryCostsForChild == null || queryCostsForChild.isEmpty()) {
                    childIndex++;
                    continue;
                }

                Cost aggregateCost = gnnkQuery.aggregator.getAggregateValue(queryCostsForChild, gnnkQuery.getWeights());

                if (currentNode.getLevel() == 0) {  // Leaf node - data entry
                    // Add to candidate results and remove worst entry
                    candidateResults.add(new AggregateSKNNQuery.Result(entryId, aggregateCost));
                    candidateResults.poll();
                    assert candidateResults.peek() != null;
                    pruningThreshold = candidateResults.peek().getAggregateCost().getCombinedCost();
                } else {  // Non-leaf node - add to search queue for further processing
                    // Only add if cost doesn't exceed current threshold
                    if (aggregateCost.getCombinedCost() <= pruningThreshold) {
                        RtreeEntry childEntry = new RtreeEntry(entryId, false);
                        NNEntry queueEntry = new NNEntry(childEntry, aggregateCost);
                        searchQueue.add(queueEntry);  // Use add() for proper priority queue behavior
                    }
                }
                childIndex++;
            }
        }

        // Convert results to list and sort by ascending cost (best first)
        List<AggregateSKNNQuery.Result> finalResults = new ArrayList<>(candidateResults);
        Collections.sort(finalResults);

        return finalResults;
    }


    /**
     * Performs a Subgroup Nearest Neighbor with Keywords (SGNNK) query using a baseline approach.
     * This algorithm finds top-k objects that minimize the aggregate distance to a subgroup of queries,
     * considering both spatial proximity and textual relevance.
     *
     * <p>The implementation uses a best-first traversal strategy where:
     * <ul>
     *   <li>Nodes are processed in order of increasing aggregate cost</li>
     *   <li>A candidate set of k best results is maintained</li>
     *   <li>Pruning occurs when node costs exceed the kth best result</li>
     *   <li>For each node, queries are sorted by cost and the subgroup of lowest-cost queries is selected</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param sgnnkQuery Query object containing multiple sub-queries, aggregation method, and subgroup size
     * @param topk Number of results to return
     * @return List of results sorted by ascending aggregate cost (best matches first), where each result
     *         contains an object ID, its aggregate cost, and the IDs of the subgroup queries used
     */
    @Override
    public List<AggregateSKNNQuery.Result> sgnnkBaseline(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk) {
        // Processing queue for tree traversal
        LinkedList<NNEntry> searchQueue = new LinkedList<>();
        searchQueue.add(new NNEntry(new RtreeEntry(rootID, false), new Cost(0, 0, 0)));

        // Priority queue to maintain the k best objects (highest cost at top for easy removal)
        PriorityQueue<AggregateSKNNQuery.Result> candidateResults =
                new PriorityQueue<>(topk, new WorstFirstNNEntryComparator());

        // Initialize with dummy objects having maximum cost
        for (int i = 0; i < topk; i++) {
            candidateResults.add(new AggregateSKNNQuery.Result(-1, new Cost(0, 0, Double.MAX_VALUE), null));
        }

        // Threshold for pruning - initially set to maximum
        double pruningThreshold = Double.MAX_VALUE;

        while (!searchQueue.isEmpty()) {
            NNEntry currentEntry = searchQueue.poll();

            // Early pruning: skip if cost exceeds current kth best result
            if (currentEntry.cost.getCombinedCost() > pruningThreshold) {
                continue;
            }

            RtreeEntry rTreeEntry = (RtreeEntry) currentEntry.entry;
            Node currentNode = readNode(rTreeEntry.getIdentifier());
            numOfVisitedNodes++;

            // Calculate costs for all queries against all children of current node
            HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, sgnnkQuery.queries, currentNode);

            // Process each child entry using TreeMap iteration
            int childIndex = 0;
            for (Map.Entry<Integer, NodeEntry> nodeEntryPair : currentNode.getNodeEntries().entrySet()) {
                Integer childId = nodeEntryPair.getKey();
                List<Cost> queryCostsForChild = childCosts.get(childIndex);

                // Find indices of queries sorted by cost (lowest cost first)
                List<Integer> sortedQueryIndices = new ArrayList<>(queryCostsForChild.size());
                for (int i = 0; i < queryCostsForChild.size(); i++) {
                    sortedQueryIndices.add(i);
                }
                sortedQueryIndices.sort(Comparator.comparingDouble(i -> queryCostsForChild.get(i).getCombinedCost()));

                // Select the subgroup of queries with lowest costs
                List<Cost> selectedQueryCosts = new ArrayList<>(sgnnkQuery.subGroupSize);
                List<Integer> selectedQueryIds = new ArrayList<>(sgnnkQuery.subGroupSize);
                List<Double> selectedQueryWeights = new ArrayList<>(sgnnkQuery.subGroupSize);

                for (int i = 0; i < sgnnkQuery.subGroupSize; i++) {
                    int queryIndex = sortedQueryIndices.get(i);
                    selectedQueryCosts.add(queryCostsForChild.get(queryIndex));
                    selectedQueryIds.add(sgnnkQuery.queries.get(queryIndex).getId());
                    selectedQueryWeights.add(sgnnkQuery.queries.get(queryIndex).getWeight());
                }

                // Calculate aggregate cost for the selected subgroup
                Cost aggregateCost = sgnnkQuery.aggregator.getAggregateValue(selectedQueryCosts, selectedQueryWeights);

                if (currentNode.getLevel() == 0) {  // Leaf node - data entry
                    // Add to candidate results and remove worst entry
                    candidateResults.add(new AggregateSKNNQuery.Result(childId, aggregateCost, selectedQueryIds));
                    candidateResults.poll();
                    assert candidateResults.peek() != null;
                    pruningThreshold = candidateResults.peek().getAggregateCost().getCombinedCost();
                } else {  // Non-leaf node - add to search queue for further processing
                    searchQueue.addFirst(new NNEntry(new RtreeEntry(childId, false), selectedQueryIds, aggregateCost));
                }

                childIndex++;
            }
        }

        // Convert results to list and sort by ascending cost (best first)
        List<AggregateSKNNQuery.Result> finalResults = new ArrayList<>(candidateResults);
        Collections.sort(finalResults);

        return finalResults;
    }


    /**
     * Performs a Group Nearest Neighbor with Keywords (GNNK) query using an efficient best-first traversal approach.
     * This algorithm finds the top-k objects that minimize the aggregate distance to a group of queries,
     * considering both spatial proximity and textual relevance simultaneously.
     *
     * <p>Key features of this implementation:
     * <ul>
     *   <li>Uses a min-heap priority queue to efficiently traverse the tree in best-first order</li>
     *   <li>Computes aggregate costs across all queries for each node/object</li>
     *   <li>Applies early termination when enough results have been found</li>
     *   <li>Preserves query identifiers for each result to enable traceability</li>
     * </ul>
     *
     * <p>This approach is more efficient than the baseline implementation ({@link #gnnkBaseline})
     * as it properly maintains the search frontier and avoids unnecessary node visits.
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param gnnkQuery Query object containing multiple sub-queries, their weights, and aggregation method
     * @param topk Number of results to return (k value)
     * @return List of results sorted by ascending aggregate cost (best matches first)
     * @see AggregateSKNNQuery
     * @see NNEntry
     */
    @Override
    public List<AggregateSKNNQuery.Result> gnnk(IDocumentIndex invertedFile, AggregateSKNNQuery gnnkQuery, int topk) {
        // Use a min-heap priority queue for best-first traversal
        PriorityQueue<NNEntry> queue = new PriorityQueue<>();
        List<AggregateSKNNQuery.Result> results = new ArrayList<>();

        // Pre-calculate query IDs once for reuse throughout the tree traversal
        List<Integer> allQueryIds = null;
        if (gnnkQuery.queries != null && !gnnkQuery.queries.isEmpty()) {
            allQueryIds = new ArrayList<>(gnnkQuery.queries.size());
            for (Query query : gnnkQuery.queries) {
                allQueryIds.add(query.getId());
            }
        }

        // Initialize search with root node
        queue.add(new NNEntry(new RtreeEntry(rootID, false), new Cost(0, 0, 0)));

        // Process nodes in best-first order until we have enough results or queue is empty
        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry currentEntry = queue.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) currentEntry.entry;

            if (rTreeEntry.isLeafEntry) {
                // We've reached a data object - add it to results
                results.add(new AggregateSKNNQuery.Result(
                        currentEntry.entry.getIdentifier(),
                        currentEntry.cost,
                        currentEntry.queryIndices
                ));
            } else {
                // We're at an internal node - process its children
                Node node = readNode(rTreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Calculate costs for all queries against all children using TreeMap structure
                HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, gnnkQuery.queries, node);

                // Enqueue each child with its aggregate cost using TreeMap entries
                int childIndex = 0;
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    Integer entryId = entry.getKey();
                    NodeEntry nodeEntry = entry.getValue();

                    // Get query costs for this child and calculate aggregate cost
                    List<Cost> queryCosts = childCosts.get(childIndex);
                    Cost aggregateCost = gnnkQuery.aggregator.getAggregateValue(queryCosts, gnnkQuery.getWeights());

                    // Determine if this child is a leaf entry
                    boolean isLeafEntry = node.getLevel() == 0;

                    // Create entry and add to queue
                    RtreeEntry childEntry = new RtreeEntry(entryId, isLeafEntry);
                    queue.add(new NNEntry(childEntry, allQueryIds, aggregateCost));

                    childIndex++;
                }
            }
        }

        // Return results sorted by cost (best matches first)
        Collections.sort(results);
        return results;
    }

//    /**
//     * Calculate query costs for all children of a node using the TreeMap structure.
//     * This method adapts the cost calculation to work with the new TreeMap-based node entries.
//     */
//    private HashMap<Integer, List<Cost>> calculateQueryCostsTreeMap(IDocumentIndex invertedFile,
//                                                                   List<Query> queries,
//                                                                   Node node) {
//        HashMap<Integer, List<Cost>> childCosts = new HashMap<>();
//
//        int childIndex = 0;
//        for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
//            NodeEntry nodeEntry = entry.getValue();
//            List<Cost> costs = new ArrayList<>();
//
//            for (Query query : queries) {
//                // Calculate spatial distance
//                double spatialDistance = calculateSpatialDistance(query.getRegion(), nodeEntry.getMBR());
//
//                // Calculate textual score
//                double textualScore = 0.0;
//                if (nodeEntry.getDocument() != null && !nodeEntry.getDocument().isEmpty()) {
//                    textualScore = calculateTextualScore(invertedFile, query.getKeywords(), nodeEntry.getDocument());
//                }
//
//                // Create cost object
//                Cost cost = new Cost(spatialDistance, textualScore, 0);
//                costs.add(cost);
//            }
//
//            childCosts.put(childIndex, costs);
//            childIndex++;
//        }
//
//        return childCosts;
//    }


    /**
     * Performs a Subgroup Nearest Neighbor with Keywords (SGNNK) query using a best-first traversal approach.
     * This algorithm finds top-k objects that minimize the aggregate distance to a selected subgroup of queries,
     * considering both spatial proximity and textual relevance.
     *
     * <p>The implementation:
     * <ul>
     *   <li>Uses a priority queue to traverse the tree in best-first order</li>
     *   <li>For each node, selects the subgroup of queries with lowest costs</li>
     *   <li>Maintains the aggregate cost for each potential result</li>
     *   <li>Returns results sorted by ascending aggregate cost (best matches first)</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param sgnnkQuery Query object containing multiple sub-queries, aggregation method, and subgroup size
     * @param topk Number of results to return
     * @return List of results sorted by ascending aggregate cost (best matches first)
     * @see AggregateSKNNQuery.Result
     */
    @Override
    public List<AggregateSKNNQuery.Result> sgnnk(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk) {
        // Min-heap priority queue for best-first traversal
        PriorityQueue<NNEntry> queue = new PriorityQueue<>();
        queue.add(new NNEntry(new RtreeEntry(rootID, false), new Cost(0, 0, 0)));

        List<AggregateSKNNQuery.Result> results = new ArrayList<>();

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry currentEntry = queue.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) currentEntry.entry;

            if (rTreeEntry.isLeafEntry) {
                // We've found a leaf entry - add it to results
                results.add(new AggregateSKNNQuery.Result(
                        currentEntry.entry.getIdentifier(),
                        currentEntry.cost,
                        currentEntry.queryIndices
                ));
            } else {
                // Process internal node
                Node node = readNode(rTreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Get costs for all queries against all children
                HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, sgnnkQuery.queries, node);

                // Process each child using proper index-based access
                int childIndex = 0;
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    int childId = entry.getKey();
                    List<Cost> queryCosts = childCosts.get(childIndex);

                    // Create list of query indices and sort by increasing cost
                    List<Integer> queryIndices = new ArrayList<>(queryCosts.size());
                    for (int i = 0; i < queryCosts.size(); i++) {
                        queryIndices.add(i);
                    }
                    queryIndices.sort(Comparator.comparingDouble(i -> queryCosts.get(i).getCombinedCost()));

                    // Select subgroup of m queries with lowest costs
                    int subGroupSize = sgnnkQuery.subGroupSize;
                    List<Cost> selectedCosts = new ArrayList<>(subGroupSize);
                    List<Integer> selectedQueryIds = new ArrayList<>(subGroupSize);
                    List<Double> selectedWeights = new ArrayList<>(subGroupSize);

                    for (int i = 0; i < subGroupSize; i++) {
                        int queryIndex = queryIndices.get(i);
                        selectedCosts.add(queryCosts.get(queryIndex));
                        selectedQueryIds.add(sgnnkQuery.queries.get(queryIndex).getId());
                        selectedWeights.add(sgnnkQuery.queries.get(queryIndex).getWeight());
                    }

                    // Calculate aggregate cost for this subgroup
                    Cost aggregateCost = sgnnkQuery.aggregator.getAggregateValue(selectedCosts, selectedWeights);

                    // Create entry for child node
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Add to queue for further processing
                    queue.add(new NNEntry(childEntry, selectedQueryIds, aggregateCost));

                    childIndex++;
                }
            }
        }

        // Sort results by increasing cost (best first)
        Collections.sort(results);
        return results;
    }


    /**
     * Performs an extended Subgroup Nearest Neighbor with Keywords (SGNNK) query that finds top-k objects
     * for all possible subgroup sizes between the specified minimum and maximum.
     *
     * <p>This extended implementation:
     * <ul>
     *   <li>Computes results for all subgroup sizes from subGroupSize to groupSize in one traversal</li>
     *   <li>Uses a best-first traversal strategy to minimize node accesses</li>
     *   <li>Applies aggressive pruning based on the worst result in each subgroup size's result set</li>
     *   <li>Returns a map of results organized by subgroup size</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param sgnnkQuery Query object containing multiple sub-queries, aggregation method, and subgroup parameters
     * @param topk Number of results to return for each subgroup size
     * @return Map where:
     *         - Key: Subgroup size (from sgnnkQuery.subGroupSize to sgnnkQuery.groupSize)
     *         - Value: List of results for that subgroup size, sorted by ascending aggregate cost (best first)
     */
    @Override
    public Map<Integer, List<AggregateSKNNQuery.Result>> sgnnkExtended(IDocumentIndex invertedFile,
                                                                       AggregateSKNNQuery sgnnkQuery,
                                                                       int topk) {
        // Initialize priority queue for tree traversal
        PriorityQueue<NNEntry> searchQueue = new PriorityQueue<>();
        NNEntry rootEntry = new NNEntry(new RtreeEntry(rootID, false), new Cost(0, 0, 0), null);
        searchQueue.add(rootEntry);

        // Create result containers for each subgroup size
        Map<Integer, PriorityQueue<AggregateSKNNQuery.Result>> subgroupResults = new HashMap<>();
        for (int subgroupSize = sgnnkQuery.subGroupSize; subgroupSize <= sgnnkQuery.groupSize; subgroupSize++) {
            // Use worst-first comparator to easily discard worst result when queue is full
            PriorityQueue<AggregateSKNNQuery.Result> candidateResults =
                    new PriorityQueue<>(topk, new WorstFirstNNEntryComparator());

            // Initialize with placeholder results having maximum cost
            for (int i = 0; i < topk; i++) {
                candidateResults.add(new AggregateSKNNQuery.Result(-1, new Cost(0, 0, Double.MAX_VALUE), null));
            }
            subgroupResults.put(subgroupSize, candidateResults);
        }

        while (!searchQueue.isEmpty()) {
            NNEntry currentEntry = searchQueue.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) currentEntry.entry;

            // Apply early pruning (except for root node)
            if (currentEntry.queryComponentCosts != null) {
                boolean shouldPruneNode = true;
                // Check if this node could improve any subgroup's results
                for (int i = 0; i < currentEntry.queryComponentCosts.size(); i++) {
                    int subgroupSize = i + sgnnkQuery.subGroupSize;
                    double pruningThreshold = subgroupResults.get(subgroupSize).peek().getAggregateCost().getCombinedCost();

                    if (currentEntry.queryComponentCosts.get(i).getCombinedCost() < pruningThreshold) {
                        shouldPruneNode = false;
                        break;
                    }
                }
                if (shouldPruneNode) continue;
            }

            // Read node data
            Node currentNode = readNode(rTreeEntry.getIdentifier());
            numOfVisitedNodes++;

            // Calculate costs for all queries against all children using TreeMap
            HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, sgnnkQuery.queries, currentNode);

            // Get all child entries from the TreeMap
            List<Integer> childIds = new ArrayList<>(currentNode.getNodeEntries().keySet());

            // Process each child of the current node
            for (int childIndex = 0; childIndex < childIds.size(); childIndex++) {
                Integer childId = childIds.get(childIndex);
                List<Cost> queryCosts = childCosts.get(childIndex);

                // Create list of query indices and sort by increasing cost
                List<Integer> sortedQueryIndices = new ArrayList<>(queryCosts.size());
                for (int queryIndex = 0; queryIndex < queryCosts.size(); queryIndex++) {
                    sortedQueryIndices.add(queryIndex);
                }
                sortedQueryIndices.sort(Comparator.comparingDouble(i -> queryCosts.get(i).getCombinedCost()));

                // Select the group of queries with lowest costs
                List<Cost> selectedQueryCosts = new ArrayList<>(sgnnkQuery.groupSize);
                List<Integer> selectedQueryIds = new ArrayList<>(sgnnkQuery.groupSize);

                for (int i = 0; i < sgnnkQuery.groupSize; i++) {
                    int queryIndex = sortedQueryIndices.get(i);
                    selectedQueryCosts.add(queryCosts.get(queryIndex));
                    selectedQueryIds.add(sgnnkQuery.queries.get(queryIndex).getId());
                }

                // Initialize aggregator and accumulate first (subGroupSize-1) queries
                sgnnkQuery.aggregator.initializeAccumulator();
                for (int i = 0; i < sgnnkQuery.subGroupSize - 1; i++) {
                    int queryIndex = sortedQueryIndices.get(i);
                    sgnnkQuery.aggregator.accumulate(selectedQueryCosts.get(i),
                            sgnnkQuery.queries.get(queryIndex).getWeight());
                }

                // Track variables for node traversal decisions
                Cost highestSubgroupCost = null;
                boolean shouldPrune = true;
                List<Cost> allSubgroupCosts = new ArrayList<>();

                // Process each possible subgroup size
                for (int i = sgnnkQuery.subGroupSize - 1; i < sgnnkQuery.groupSize; i++) {
                    // Add one more query to the aggregation
                    int queryIndex = sortedQueryIndices.get(i);
                    sgnnkQuery.aggregator.accumulate(selectedQueryCosts.get(i),
                            sgnnkQuery.queries.get(queryIndex).getWeight());

                    // Get the current subgroup's aggregate cost
                    Cost aggregateCost = sgnnkQuery.aggregator.getAccumulatedValue();
                    allSubgroupCosts.add(aggregateCost);

                    // Get the current subgroup size and its results queue
                    int subgroupSize = i + 1;
                    PriorityQueue<AggregateSKNNQuery.Result> subgroupQueue = subgroupResults.get(subgroupSize);
                    List<Integer> subgroupQueryIds = selectedQueryIds.subList(0, subgroupSize);

                    // Check if this result improves the current top-k
                    assert subgroupQueue.peek() != null;
                    if (aggregateCost.getCombinedCost() < subgroupQueue.peek().getAggregateCost().getCombinedCost()) {
                        shouldPrune = false;

                        // If at leaf level, add the POI to results
                        if (currentNode.getLevel() == 0) {
                            subgroupQueue.add(new AggregateSKNNQuery.Result(childId, aggregateCost, subgroupQueryIds));
                            subgroupQueue.poll(); // Remove worst result
                        }

                        // Track the highest cost among all subgroups for this child
                        if (highestSubgroupCost == null ||
                                highestSubgroupCost.getCombinedCost() < aggregateCost.getCombinedCost()) {
                            highestSubgroupCost = aggregateCost;
                        }
                    }
                }

                // For non-leaf nodes that could improve results, add to search queue
                if (currentNode.getLevel() > 0 && !shouldPrune) {
                    RtreeEntry childEntry = new RtreeEntry(childId, false);
                    searchQueue.add(new NNEntry(childEntry, highestSubgroupCost, allSubgroupCosts));
                }
            }
        }

        // Convert priority queues to sorted result lists
        Map<Integer, List<AggregateSKNNQuery.Result>> finalResults = new HashMap<>();
        for (Integer subgroupSize : subgroupResults.keySet()) {
            List<AggregateSKNNQuery.Result> sortedResults = new ArrayList<>(subgroupResults.get(subgroupSize));
            Collections.sort(sortedResults); // Sort by ascending cost (best first)
            finalResults.put(subgroupSize, sortedResults);
        }

        return finalResults;
    }


    //==========================================================================================
    //================================== Boolean Range and KNN Queries =========================
    //==========================================================================================


    /**
     * Performs a Boolean Range Query (BRQ) using a best-first traversal approach.
     * This algorithm finds all objects that match a set of keywords within a specified spatial radius.
     *
     * <p>The implementation uses a priority queue to traverse the R-tree in best-first order,
     * ensuring efficient access to relevant nodes while applying keyword filters at each step.
     *
     * @param invertedFile Document index used for keyword filtering
     * @param query SKNNQuery object containing keywords and spatial location
     * @param radius Search radius for spatial proximity
     * @return List of results sorted by ascending distance, where each result contains an object ID and its distance
     */
    @Override
    public List<SKNNQuery.Result> booleanRangeQuery(IDocumentIndex invertedFile, SKNNQuery query, float radius) {
        // Initialize priority queue for best-first traversal based on minimum distance
        PriorityQueue<NNEntry> searchQueue = new PriorityQueue<>(new NNEntryComparatorMinDistance());
        // Start search from root node
        searchQueue.add(new NNEntry(new RtreeEntry(rootID, false), 0.0));

        List<SKNNQuery.Result> results = new ArrayList<>();

        while (!searchQueue.isEmpty()) {
            NNEntry currentEntry = searchQueue.poll();
            RtreeEntry currentRtreeEntry = (RtreeEntry) currentEntry.entry;

            if (currentRtreeEntry.isLeafEntry) {
                // This is a data entry (POI)
                // Skip if distance exceeds search radius
                if (currentEntry.getSpatialCost() > radius) {
                    break; // All remaining entries will be farther away
                }

                // Add to results with spatial distance
                results.add(new SKNNQuery.Result(currentEntry.entry.getIdentifier(), currentEntry.getSpatialCost()));
            } else {
                // This is an internal node
                Node node = readNode(currentRtreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Get keyword filter for all children of this node
                HashMap<Integer, Integer> keywordMatchCounts = invertedFile.booleanFilter(
                        node.getIdentifier(),
                        (ArrayList<Integer>) query.getKeywords()
                );

                // Process each child entry in the node using TreeMap
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    int childId = entry.getKey();
                    NodeEntry nodeEntry = entry.getValue();

                    // Check if child matches all keywords
                    Integer matchCount = keywordMatchCounts.get(childId);
                    if (matchCount == null || matchCount < query.getKeywords().size()) {
                        continue; // Skip nodes that don't contain all keywords
                    }

                    // Create appropriate entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate minimum distance to child node and add to queue
                    double minDistance = nodeEntry.getMBR().getMinimumDistance(query.getLocation());
                    // Only add to queue if within search radius
                    if (minDistance <= radius) {
                        searchQueue.add(new NNEntry(childEntry, minDistance));
                    }
                }
            }
        }

        // Sort results by increasing distance
        Collections.sort(results);
        //logger.debug("Number of BRQ results: Radius = {} - Number: {}", radius, results.size());
        return results;
    }


    /**
     * Performs a Boolean KNN Query (BKQ) to find the top-k spatial objects that contain all query keywords.
     * This algorithm uses a best-first traversal approach to efficiently retrieve objects based on spatial
     * proximity while ensuring they satisfy the keyword constraints.
     *
     * @param invertedFile Document index used for keyword filtering
     * @param query SKNNQuery object containing query location and keywords
     * @param topk Number of results to return
     * @return List of results sorted by ascending distance
     */
    @Override
//    public List<SKNNQuery.Result> booleanKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
//        // Priority queue for best-first traversal based on minimum distance
//        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());
//
//        // Start search from root node
//        queue.add(new NNEntry(new RtreeEntry(rootID, false), 0.0));
//        List<SKNNQuery.Result> results = new ArrayList<>();
//
//        while (!queue.isEmpty() && results.size() < topk) {
//            NNEntry current = queue.poll();
//            RtreeEntry rtreeEntry = (RtreeEntry) current.entry;
//
//            if (rtreeEntry.isLeafEntry) {
//                // This is a data object - add to results
//                results.add(new SKNNQuery.Result(current.entry.getIdentifier(), current.getSpatialCost()));
//            } else {
//                // Process internal node
//                Node node = readNode(rtreeEntry.getIdentifier());
//                numOfVisitedNodes++;
//
//                // Get keyword filter for all children of this node
//                HashMap<Integer, Integer> filter = invertedFile.booleanFilter(
//                        node.getIdentifier(),
//                        (ArrayList<Integer>) query.getKeywords()
//                );
//
//                // Process each child of the current node
//                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
//                    int childId = entry.getKey();
//                    NodeEntry nodeEntry = entry.getValue();
//
//                    // Check if child contains all keywords
//                    Integer matchCount = filter.get(childId);
//                    if (matchCount == null || matchCount < query.getKeywords().size()) {
//                        continue; // Skip nodes that don't contain all keywords
//                    }
//
//                    // Create appropriate entry based on node level
//                    boolean isLeafEntry = node.getLevel() == 0;
//                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);
//
//                    // Calculate minimum distance to child node and add to queue
//                    double minDistance = nodeEntry.getMBR().getMinimumDistance(query.getLocation());
//                    queue.add(new NNEntry(childEntry, minDistance));
//                }
//            }
//        }
//
//        // Sort results by increasing distance
//        Collections.sort(results);
//        return results;
//    }

    public List<SKNNQuery.Result> booleanKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
        // Priority queue for best-first traversal based on minimum distance
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());

        // Start search from root node
        queue.add(new NNEntry(new RtreeEntry(rootID, false), 0.0));
        List<SKNNQuery.Result> results = new ArrayList<>();
        double kthDistance = Double.MAX_VALUE;

        while (!queue.isEmpty()) {
            NNEntry current = queue.poll();
            RtreeEntry rtreeEntry = (RtreeEntry) current.entry;

            // Early termination: if current entry distance is >= kth distance and we have k results
            if (results.size() >= topk && current.getSpatialCost() >= kthDistance) {
                break;
            }

            if (rtreeEntry.isLeafEntry) {
                // This is a data object - add to results
                results.add(new SKNNQuery.Result(current.entry.getIdentifier(), current.getSpatialCost()));

                // Update kth distance when we have enough results
                if (results.size() == topk) {
                    Collections.sort(results);
                    kthDistance = results.get(topk - 1).getSpatialCost();
                }
            } else {
                // Process internal node
                Node node = readNode(rtreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Get keyword filter for all children of this node
                HashMap<Integer, Integer> filter = invertedFile.booleanFilter(
                        node.getIdentifier(),
                        (ArrayList<Integer>) query.getKeywords()
                );

                // Process each child of the current node
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    int childId = entry.getKey();
                    NodeEntry nodeEntry = entry.getValue();

                    // Check if child contains all keywords
                    Integer matchCount = filter.get(childId);
                    if (matchCount == null || matchCount < query.getKeywords().size()) {
                        continue; // Skip nodes that don't contain all keywords
                    }

                    // Calculate minimum distance to child node
                    double minDistance = nodeEntry.getMBR().getMinimumDistance(query.getLocation());

                    // Only add to queue if it could potentially improve results
                    if (results.size() < topk || minDistance < kthDistance) {
                        // Create appropriate entry based on node level
                        boolean isLeafEntry = node.getLevel() == 0;
                        RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);
                        queue.add(new NNEntry(childEntry, minDistance));
                    }
                }
            }
        }

        // Sort final results by increasing distance and return only top-k
        Collections.sort(results);
        return results.size() > topk ? results.subList(0, topk) : results;
    }


    /**
     * Performs a Top-k Keyword Nearest Neighbor (Top-k KNN) query to find spatially closest objects
     * that are also textually relevant to the query keywords.
     *
     * <p>This implementation uses a best-first traversal approach where:
     * <ul>
     *   <li>Nodes are processed in order of increasing combined cost (spatial + textual)</li>
     *   <li>Pruning occurs when enough results are found or when minimum distance exceeds current threshold</li>
     *   <li>Both spatial proximity and textual relevance are considered in the ranking</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param query Query object containing spatial location and keywords
     * @param topk Number of results to return
     * @return List of results sorted by ascending combined cost (best matches first)
     */
    @Override
//    public List<SKNNQuery.Result> topkKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
//        // Initialize priority queue for best-first traversal
//        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());
//        // Start search from root node
//        queue.add(new NNEntry(new RtreeEntry(rootID, false), 0.0));
//
//        // Track results and current distance threshold
//        List<SKNNQuery.Result> results = new ArrayList<>();
//        int resultsFound = 0;
//        double distanceThreshold = Double.MAX_VALUE;
//
//        while (!queue.isEmpty() && results.size() < topk) {
//            NNEntry currentEntry = queue.poll();
//            RtreeEntry rtreeEntry = (RtreeEntry) currentEntry.entry;
//
//            numOfVisitedNodes++;
//
//            if (rtreeEntry.isLeafEntry) {
//                // This is a data object (POI)
//                // Early termination check - either we have enough results or distance exceeds threshold
//                if (resultsFound >= topk || currentEntry.getSpatialCost() > distanceThreshold) {
//                    break;
//                }
//
//                // Add to results and update threshold
//                results.add(new SKNNQuery.Result(
//                        rtreeEntry.getIdentifier(),
//                        currentEntry.getIrCost(),
//                        currentEntry.getSpatialCost()
//                ));
//                resultsFound++;
//                distanceThreshold = currentEntry.getSpatialCost();
//            } else {
//                // Process internal node
//                Node node = readNode(rtreeEntry.getIdentifier());
//
//                // Load inverted file for current node
//                //invertedFile.load(node.getIdentifier());
//
//                // Get keyword relevance scores for all children
//                HashMap<Integer, Double> relevanceScores = (numberOfClusters != 0)
//                        ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.getKeywords(), query.getKeywordWeights())
//                        : invertedFile.rankingSum(node.getIdentifier(), (ArrayList<Integer>) query.getKeywords(), query.getKeywordWeights());
//
//                // Process each child node
//                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
//                    int childId = entry.getKey();
//                    NodeEntry nodeEntry = entry.getValue();
//
//                    // Skip if no IR score available (no textual relevance)
//                    Double irScore = relevanceScores.get(childId);
//                    if (irScore == null) {
//                        continue;
//                    }
//
//                    // Create entry based on node level
//                    boolean isLeafEntry = node.getLevel() == 0;
//                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);
//
//                    // Calculate combined score using both spatial and textual measures
//                    double spatialDistance = nodeEntry.getMBR().getMinimumDistance(query.getLocation());
//                    double combinedScore = combinedScore(spatialDistance, irScore);
//
//                    // Add to queue for further processing
//                    queue.add(new NNEntry(childEntry, combinedScore));
//                }
//            }
//        }
//
//        // Sort results by combined score (best first)
//        Collections.sort(results);
//        return results;
//    }


    public List<SKNNQuery.Result> topkKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
        // Initialize priority queue for best-first traversal based on combined score
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(Comparator.comparingDouble(e -> e.cost.getCombinedCost()));
        // Start search from root node
        queue.add(new NNEntry(new RtreeEntry(rootID, false), new Cost(0.0, 0.0, 0.0)));

        List<SKNNQuery.Result> results = new ArrayList<>();
        double combinedThreshold = Double.MAX_VALUE;

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry currentEntry = queue.poll();
            RtreeEntry rtreeEntry = (RtreeEntry) currentEntry.entry;

            numOfVisitedNodes++;

            // Early termination if current entry exceeds threshold and we have enough results
            if (results.size() >= topk && currentEntry.cost.getCombinedCost() >= combinedThreshold) {
                break;
            }

            if (rtreeEntry.isLeafEntry) {
                // This is a data object (POI) - add to results
                results.add(new SKNNQuery.Result(
                        rtreeEntry.getIdentifier(),
                        currentEntry.cost.getCombinedCost(),
                        currentEntry.cost.getSpatialCost()
                ));

                // Update threshold when we have k results
                if (results.size() == topk) {
                    Collections.sort(results);
                    combinedThreshold = results.get(topk - 1).getCombinedCost();
                }
            } else {
                // Process internal node
                Node node = readNode(rtreeEntry.getIdentifier());

                // Get keyword relevance scores for all children
                HashMap<Integer, Double> relevanceScores = (numberOfClusters != 0)
                        ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.getKeywords(), query.getKeywordWeights())
                        : invertedFile.rankingSum(node.getIdentifier(), (ArrayList<Integer>) query.getKeywords(), query.getKeywordWeights());

                // Process each child node
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    int childId = entry.getKey();
                    NodeEntry nodeEntry = entry.getValue();

                    // Skip if no IR score available (no textual relevance)
                    Double irScore = relevanceScores.get(childId);
                    if (irScore == null) {
                        continue;
                    }

                    // Calculate combined score using both spatial and textual measures
                    double spatialDistance = nodeEntry.getMBR().getMinimumDistance(query.getLocation());
                    double combinedScore = combinedScore(spatialDistance, irScore);

                    // Only add to queue if it could potentially improve results
                    if (results.size() < topk || combinedScore < combinedThreshold) {
                        // Create entry based on node level
                        boolean isLeafEntry = node.getLevel() == 0;
                        RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                        // Add to queue with proper cost structure
                        queue.add(new NNEntry(childEntry, new Cost(irScore, spatialDistance, combinedScore)));
                    }
                }
            }
        }

        // Sort final results by combined score (best first) and return only top-k
        Collections.sort(results);
        return results.size() > topk ? results.subList(0, topk) : results;
    }


    //==========================================================================================
    //====================================== JOIN SK Queries ===================================
    //==========================================================================================

    // TODO: IMPORTANT: For now, change method call in QueryLogic, line 599, to swap methods


    /**
      * Performs a Self-Join SK Query using a best-first traversal approach.
      * This algorithm finds pairs of objects that are spatially close and textually similar,
      * based on configurable thresholds for both dimensions.
      *
      * <p>Key features of this implementation:
      * <ul>
      *   <li>Uses a priority queue for best-first traversal of the R-tree</li>
      *   <li>Maintains a set to track processed pairs to avoid duplicates</li>
      *   <li>Applies both spatial and textual thresholds during pruning</li>
      *   <li>Supports different threshold adjustment strategies</li>
      * </ul>
      *
      * @param invertedFile Document index used for textual relevance calculation
      * @param query SKJoinQuery object containing keywords and query parameters
      * @param spatialThreshold Maximum spatial distance threshold for joining objects
      * @param textualThreshold Minimum textual similarity threshold for joining objects
      * @param thresholdPolicy Strategy for adjusting thresholds (STRICT or COMBINED_COST)
      * @param joinStrategy Strategy for joining node entries (PLANE_SWEEP or NONE)
      * @return List of result pairs sorted by ascending combined cost (best matches first)
      */
    @Override
    public List<SKJoinQuery.Result> selfJoinSKQueryBestFirst(IDocumentIndex invertedFile, SKJoinQuery query,
                                                             float spatialThreshold, float textualThreshold,
                                                             ThresholdPolicy thresholdPolicy,
                                                             JoinStrategy joinStrategy, SimilarityType similarityType) {
        // Initialize priority queue for best-first traversal
        PriorityQueue<NNEntryPair> queue = new PriorityQueue<>(new NNEntryPairComparatorSpatialFirst());
        queue.add(new NNEntryPair(new RtreeEntry(rootID, false), new RtreeEntry(rootID, false), Double.MIN_VALUE, Double.MAX_VALUE, Double.MIN_VALUE));

        // Track results and threshold
        List<SKJoinQuery.Result> results = new ArrayList<>();
        double combinedThreshold = combinedScore(spatialThreshold, textualThreshold);
        int priorityQueueMaxSize = queue.size();    // Maximum size of the priority queue to control memory usage

        // Set for tracking processed pairs to avoid duplicates
        Set<Integer> processedPairs = new HashSet<>();

        while (!queue.isEmpty()) {
            NNEntryPair currentEntry = queue.poll();
            RtreeEntry rtreeEntry1 = currentEntry.entry1;
            RtreeEntry rtreeEntry2 = currentEntry.entry2;

            // Check leaf entries (actual data objects)
            if (rtreeEntry1.isLeafEntry && rtreeEntry2.isLeafEntry) {
                int id1 = rtreeEntry1.getIdentifier();
                int id2 = rtreeEntry2.getIdentifier();

                if (id1 == id2) {
                    continue; // Skip self-joins
                }

                // Create a unique key for this pair to avoid duplicates
                int pairKey = Objects.hash(Math.min(id1, id2), Math.max(id1, id2));

                if (processedPairs.contains(pairKey)) {
                    continue;
                }
                processedPairs.add(pairKey);

                // Add valid pair to results
                results.add(new SKJoinQuery.Result(id1, id2, currentEntry.spatialCost,
                        currentEntry.textualCost, currentEntry.combinedCost));

                numOfVisitedNodes++;
            } else {    // Process internal nodes
                Node nodeX = readNode(rtreeEntry1.getIdentifier());
                Node nodeY = readNode(rtreeEntry2.getIdentifier());
                numOfVisitedNodes += 2;

                HashMap<Integer, Double> relevanceScores = null;

                if (textualThreshold > 0) {
                    // Calculate textual similarity bounds for the pair of nodes
                    if (numberOfClusters > 0) {
                        relevanceScores = invertedFile.calculateTextualRelevancyClusterEnhance(
                                nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType);
                    } else {
                        // Use standard relevance calculation
                        relevanceScores = invertedFile.calculateTextualRelevancy(
                                nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType);
                    }

                    // Early exit if either node has no relevant keywords
                    if (relevanceScores == null || relevanceScores.isEmpty()) {
                        continue;
                    }
                }

                final boolean isSelfJoin = (nodeX.getIdentifier() == nodeY.getIdentifier());
                final boolean isLeafEntry = nodeX.isLeaf();

                // Choose join strategy: plane-sweep or nested loop
                if (joinStrategy == JoinStrategy.PLANE_SWEEP) {
                    // Apply plane-sweep algorithm for efficient spatial join processing
                    List<CandidatePair> candidatePairs = generatePlaneSweepJoin(nodeX, nodeY, spatialThreshold, textualThreshold, relevanceScores);

                    // Process candidate pairs from plane-sweep
                    for (CandidatePair candidate : candidatePairs) {
                        final int childIdX = candidate.childIdX;
                        final int childIdY = candidate.childIdY;

                        // Skip if childIdX is greater than childIdY to avoid duplicates
                        if (isSelfJoin && childIdX > childIdY) {
                            continue;
                        }

                        // Calculate combined score
                        double combinedScore = combinedScore(candidate.spatialDistance, candidate.textualUpperBound);

                        // Skip pairs that don't meet the thresholds
                        if (candidate.spatialDistance > spatialThreshold || candidate.textualUpperBound < textualThreshold) {
                            continue;
                        }

                        // Create entries based on node level
                        RtreeEntry childEntryX = new RtreeEntry(candidate.childIdX, isLeafEntry);
                        RtreeEntry childEntryY = new RtreeEntry(candidate.childIdY, isLeafEntry);

                        // Add to queue for further processing
                        queue.add(new NNEntryPair(childEntryX, childEntryY, candidate.spatialDistance,
                                candidate.textualUpperBound, combinedScore));
                    }
                } else {
                    // Use nested loop approach (original implementation)
                    // Get node entries once for better performance
                    final TreeMap<Integer, NodeEntry> entriesX = nodeX.getNodeEntries();
                    final TreeMap<Integer, NodeEntry> entriesY = nodeY.getNodeEntries();

                    // Generate all potential pairs between children of nodeX and nodeY
                    for (Map.Entry<Integer, NodeEntry> entryX : entriesX.entrySet()) {
                        final int childIdX = entryX.getKey();
                        final NodeEntry nodeEntryX = entryX.getValue();
                        final Region mbrX = nodeEntryX.getMBR();

                        for (Map.Entry<Integer, NodeEntry> entryY : entriesY.entrySet()) {
                            final int childIdY = entryY.getKey();
                            final NodeEntry nodeEntryY = entryY.getValue();
                            final Region mbrY = nodeEntryY.getMBR();

                            // Skip redundant pairs (when processing same node, avoid duplicate pairs)
                            if (isSelfJoin && childIdX > childIdY) {
                                continue; // Skip if childIdX is greater than childIdY to avoid duplicates
                            }

                            // Calculate spatial distance first (cheaper operation)
                            final double spatialDistance = mbrX.getMinimumDistance(mbrY);
                            // Early spatial pruning - skip if distance exceeds threshold
                            if (spatialDistance > spatialThreshold) {
                                continue;
                            }

                            // Calculate textual similarity when textual threshold is active
                            double textualUpperBound = 1.0;
                            if (textualThreshold > 0) {
                                // Get minimum textual upper bound score between the two children for conservative estimation
                                final double scoreX = relevanceScores.getOrDefault(childIdX, 0.0);
                                final double scoreY = relevanceScores.getOrDefault(childIdY, 0.0);
                                textualUpperBound = Math.min(scoreX, scoreY);

                                // Skip if textual similarity doesn't meet threshold
                                if (textualUpperBound < textualThreshold) {
                                    continue;
                                }
                            }

                            // Calculate combined score only after both spatial and textual criteria pass
                            final double combinedScore = combinedScore(spatialDistance, textualUpperBound);

                            // Final combined threshold check
//                            if (combinedScore > combinedThreshold) {
//                                continue;
//                            }

                            // Create R-tree entries for the child nodes
                            final RtreeEntry childEntryX = new RtreeEntry(childIdX, isLeafEntry);
                            final RtreeEntry childEntryY = new RtreeEntry(childIdY, isLeafEntry);

                            // Add promising pair to queue for further processing
                            queue.add(new NNEntryPair(childEntryX, childEntryY, spatialDistance,
                                    textualUpperBound, combinedScore));
                        }
                    }
                }
            }
            priorityQueueMaxSize = Math.max(priorityQueueMaxSize, queue.size());
        }

        // Sort results by combined score (best first)
        Collections.sort(results);
        logger.debug("[BestFirst] Number of results: {}", results.size());
        logger.info("[BestFirst] Maximum priority queue size: {}", priorityQueueMaxSize);
        return results;
    }



    //==========================================================================================
    //=================================== Recursive JOIN =======================================
    //==========================================================================================

    /**
      * Performs a recursive self-join SK query using a depth-first traversal strategy.
      * This method explores the IR-tree recursively, processing pairs of nodes and applying
      * spatial and textual filtering to find matching object pairs.
      *
      * <p>Key features:
      * <ul>
      *   <li>Uses depth-first traversal for memory efficiency</li>
      *   <li>Applies early filtering based on both spatial and textual thresholds</li>
      *   <li>Leverages inverted files for optimized textual similarity checks</li>
      *   <li>Handles both spatial proximity and keyword matching requirements</li>
      * </ul>
      *
      * @param invertedFile Document index for calculating textual relevance scores
      * @param query Query parameters including keywords and their weights
      * @param spatialThreshold Maximum allowed spatial distance between object pairs
      * @param textualThreshold Minimum required textual similarity between pairs
      * @param thresholdPolicy Strategy for adjusting thresholds (STRICT or COMBINED_COST)
      * @return List of matching object pairs sorted by combined similarity score
      */
    @Override
    public List<SKJoinQuery.Result> selfJoinSKQueryRecursive(IDocumentIndex invertedFile, SKJoinQuery query,
                                                             float spatialThreshold, float textualThreshold,
                                                             ThresholdPolicy thresholdPolicy, JoinStrategy joinStrategy,
                                                             SimilarityType similarityType) {
        List<SKJoinQuery.Result> results = new ArrayList<>();

        // Start recursive traversal from root
        NNEntryPair rootEntry = new NNEntryPair(
                new RtreeEntry(rootID, false),
                new RtreeEntry(rootID, false),
                Double.MIN_VALUE, Double.MAX_VALUE, Double.MIN_VALUE
        );

        selfJoinSKQueryRecursiveTraversal(rootEntry, invertedFile, query, spatialThreshold, textualThreshold,
                thresholdPolicy, joinStrategy, similarityType, results);

        // Sort results by combined score (best first)(lower is better)
        Collections.sort(results);
        logger.debug("[Recursive] Number of results: {}",  results.size());
        return results;
    }


    /**
      * Recursive traversal method for self-join SK query using depth-first search.
      * This method processes pairs of nodes, applying spatial and textual filtering,
      * to find matching object pairs that satisfy both distance and similarity thresholds.
      *
      * @param pairEntry Current pair of R-tree entries to process
      * @param invertedFile Document index for textual relevance calculation
      * @param query Query parameters including keywords and weights
      * @param spatialThreshold Maximum allowed spatial distance between pairs
      * @param textualThreshold Minimum required textual similarity between pairs
      * @param thresholdPolicy Strategy for threshold application (STRICT or COMBINED_COST)
      * @param joinStrategy Algorithm strategy for joining nodes (PLANE_SWEEP or NONE)
      * @param results List to collect matching object pairs that meet all criteria
      */
    private void selfJoinSKQueryRecursiveTraversal(NNEntryPair pairEntry, IDocumentIndex invertedFile,
                                                   SKJoinQuery query, float spatialThreshold, float textualThreshold,
                                                   ThresholdPolicy thresholdPolicy, JoinStrategy joinStrategy,
                                                   SimilarityType similarityType, List<SKJoinQuery.Result> results) {
        final RtreeEntry rtentryX = pairEntry.entry1;
        final RtreeEntry rtentryY = pairEntry.entry2;
        final int nodeIdX = rtentryX.getIdentifier();
        final int nodeIdY = rtentryY.getIdentifier();

        numOfVisitedNodes += 2;

        final Node nodeX = readNode(nodeIdX);
        final Node nodeY = readNode(nodeIdY);
        final boolean isSelfJoin = (nodeIdX == nodeIdY);

        // Base case: both nodes are leaf nodes (level 0)
        if (nodeX.isLeaf() && nodeY.isLeaf()) {
            processLeafNodes(nodeX, nodeY, isSelfJoin, invertedFile, query,
                            spatialThreshold, textualThreshold, thresholdPolicy, similarityType, results);
            return;
        }

        // Process internal nodes based on join strategy
        switch (joinStrategy) {
            case PLANE_SWEEP:
                processInternalNodesWithPlainSweep(nodeX, nodeY, invertedFile, query,
                        spatialThreshold, textualThreshold, thresholdPolicy, joinStrategy, similarityType, results);
                break;
            case DEFAULT:
                processInternalNodes(nodeX, nodeY, invertedFile, query,
                        spatialThreshold, textualThreshold, thresholdPolicy, joinStrategy, similarityType, results);
                break;
            default:
                throw new IllegalArgumentException("Unsupported join strategy: " + joinStrategy);
        }
    }

    /**
      * Processes pairs of leaf nodes and accumulates results based on spatial and textual thresholds.
      * This method handles the actual data objects (POIs) at the leaf level of the IR-tree and applies
      * the filtering criteria to find matching pairs.
      *
      * <p>Key features:
      * <ul>
      *   <li>Processes actual data objects stored in leaf nodes</li>
      *   <li>Applies spatial distance filtering using MBR calculations</li>
      *   <li>Calculates textual similarity using inverted file index</li>
      *   <li>Handles duplicate avoidance for self-join cases</li>
      * </ul>
      *
      * @param nodeX First leaf node containing POI data objects
      * @param nodeY Second leaf node containing POI data objects
      * @param isSelfJoin Flag indicating if nodeX and nodeY are the same node (self-join case)
      * @param invertedFile Index structure for efficient textual relevance calculation
      * @param query Contains search keywords and their associated weights
      * @param spatialThreshold Maximum allowed spatial distance between POI pairs
      * @param textualThreshold Minimum required textual similarity between POI pairs
      * @param thresholdPolicy Strategy for applying thresholds (STRICT or COMBINED_COST)
      * @param results Collection to store matching POI pairs that satisfy all criteria
      */
    private void processLeafNodes(Node nodeX, Node nodeY, boolean isSelfJoin,
                                  IDocumentIndex invertedFile, SKJoinQuery query,
                                  float spatialThreshold, float textualThreshold,
                                  ThresholdPolicy thresholdPolicy,
                                  SimilarityType similarityType, List<SKJoinQuery.Result> results) {

        // Pre-calculate textual relevance scores once
        HashMap<Integer, Double> relevanceScores = null;
        if (textualThreshold > 0) {
            if (numberOfClusters > 0) {
                relevanceScores = invertedFile.calculateTextualRelevancyClusterEnhance(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType);
            } else {
                relevanceScores = invertedFile.calculateTextualRelevancy(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType);
            }

            if (relevanceScores == null || relevanceScores.isEmpty()) {
                return;
            }
        }

        // Calculate combined threshold based on spatial and textual thresholds
        final double combineThreshold = combinedScore(spatialThreshold, textualThreshold);

        // Work directly with TreeMap entries for better performance
        TreeMap<Integer, NodeEntry> entriesX = nodeX.getNodeEntries();
        TreeMap<Integer, NodeEntry> entriesY = nodeY.getNodeEntries();

        // Process all pairs between the two nodes
        for (Map.Entry<Integer, NodeEntry> entryX : entriesX.entrySet()) {
            int objectIdX = entryX.getKey();
            NodeEntry nodeEntryX = entryX.getValue();

            for (Map.Entry<Integer, NodeEntry> entryY : entriesY.entrySet()) {
                int objectIdY = entryY.getKey();
                NodeEntry nodeEntryY = entryY.getValue();

                // Skip duplicate pairs in self-join scenarios
                if (isSelfJoin && objectIdX >= objectIdY) {
                    continue;
                }

                // Calculate spatial distance between MBRs of the two entries
                double spatialDistance = nodeEntryX.getMBR().getMinimumDistance(nodeEntryY.getMBR());

                // Calculate textual similarity
                double textualSimilarity = 1.0;
                if (textualThreshold > 0) {
                    textualSimilarity = Math.min(
                            relevanceScores.getOrDefault(objectIdX, 0.0),
                            relevanceScores.getOrDefault(objectIdY, 0.0));
                }

                if (thresholdPolicy == ThresholdPolicy.STRICT) {
                    // Strict pruning: skip if spatial distance exceeds threshold or textual similarity is below threshold
                    if (spatialDistance > spatialThreshold || textualSimilarity < textualThreshold) {
                        continue;
                    }
                } else if (thresholdPolicy == ThresholdPolicy.COMBINED_COST) {
                    // Combined pruning: calculate combined score
                    double combinedScore = combinedScore(spatialDistance, textualSimilarity);
                    // Check if combined score exceeds threshold (lower is better)
                    if (combinedScore > combineThreshold) {
                        continue;
                    }
                } else {
                    throw new IllegalArgumentException("Unsupported threshold adjustment strategy: " + thresholdPolicy);
                }

                results.add(new SKJoinQuery.Result(objectIdX, objectIdY, spatialDistance, textualSimilarity,
                        combinedScore(spatialDistance, textualSimilarity)));
            }
        }
    }

    /**
      * Processes pairs of internal nodes using nested loop join and recursively traverses the IR-tree structure.
      * This method evaluates pairs of internal nodes, applying spatial and textual filtering criteria to prune
      * the search space before recursively processing their child nodes.
      *
      * <p>Key features:
      * <ul>
      *   <li>Applies nested loop join strategy for processing node pairs</li>
      *   <li>Uses early pruning based on spatial and textual thresholds</li>
      *   <li>Handles self-join scenarios by avoiding duplicate pairs</li>
      *   <li>Supports different threshold adjustment strategies</li>
      * </ul>
      *
      * @param nodeX First internal node to process
      * @param nodeY Second internal node to process
      * @param invertedFile Document index for calculating textual relevance scores
      * @param query Contains search keywords and their weights
      * @param spatialThreshold Maximum allowed spatial distance between node pairs
      * @param textualThreshold Minimum required textual similarity between node pairs
      * @param thresholdPolicy Strategy for threshold application (STRICT or COMBINED_COST)
      * @param joinStrategy Algorithm strategy for joining nodes (PLANE_SWEEP or NONE)
      * @param results Collection to store matching pairs that satisfy all criteria
      */
    private void processInternalNodes(Node nodeX, Node nodeY,
                                      IDocumentIndex invertedFile, SKJoinQuery query,
                                      float spatialThreshold, float textualThreshold,
                                      ThresholdPolicy thresholdPolicy, JoinStrategy joinStrategy,
                                      SimilarityType similarityType, List<SKJoinQuery.Result> results) {

        // Pre-calculate textual relevance scores once if textual threshold is active
        HashMap<Integer, Double> relevanceScores = null;
        if (textualThreshold > 0) {
            relevanceScores = (numberOfClusters > 0)
                    ? invertedFile.calculateTextualRelevancyClusterEnhance(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType)
                    : invertedFile.calculateTextualRelevancy(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType);

            // Early exit if no textual relevance found
            if (relevanceScores == null || relevanceScores.isEmpty()) {
                return;
            }
        }

        final boolean isSelfJoin = (nodeX.getIdentifier() == nodeY.getIdentifier());
        final boolean isLeafEntry = nodeX.isLeaf();

        // Get node entries once for better performance
        final TreeMap<Integer, NodeEntry> entriesX = nodeX.getNodeEntries();
        final TreeMap<Integer, NodeEntry> entriesY = nodeY.getNodeEntries();

        // Process all pairs between the two nodes
        for (Map.Entry<Integer, NodeEntry> entryX : entriesX.entrySet()) {
            final int childIdX = entryX.getKey();
            final NodeEntry nodeEntryX = entryX.getValue();
            final Region mbrX = nodeEntryX.getMBR();

            for (Map.Entry<Integer, NodeEntry> entryY : entriesY.entrySet()) {
                final int childIdY = entryY.getKey();
                final NodeEntry nodeEntryY = entryY.getValue();
                final Region mbrY = nodeEntryY.getMBR();

                // Skip if childIdX is greater than childIdY to avoid duplicates
                if (isSelfJoin && childIdX > childIdY) {
                    continue;
                }

                // Early spatial pruning - calculate distance only once
                final double spatialDistance = mbrX.getMinimumDistance(mbrY);
                if (spatialDistance > spatialThreshold) {
                    continue; // Skip pairs that don't meet the spatial threshold
                }

                // Calculate textual upper bound only if textual threshold is active
                double textualUpperBound = 1.0;
                if (textualThreshold > 0) {
                    final double scoreX = relevanceScores.getOrDefault(childIdX, 0.0);
                    final double scoreY = relevanceScores.getOrDefault(childIdY, 0.0);
                    textualUpperBound = Math.min(scoreX, scoreY);

                    // Early textual pruning
                    if (textualUpperBound < textualThreshold) {
                        continue;
                    }
                }

                // Create entries for recursive call
                final RtreeEntry childEntryX = new RtreeEntry(childIdX, isLeafEntry);
                final RtreeEntry childEntryY = new RtreeEntry(childIdY, isLeafEntry);
                final double combinedScore = combinedScore(spatialDistance, textualUpperBound);

                // Recursive traversal
                selfJoinSKQueryRecursiveTraversal(
                        new NNEntryPair(childEntryX, childEntryY, spatialDistance, textualUpperBound, combinedScore),
                        invertedFile, query, spatialThreshold, textualThreshold, thresholdPolicy, joinStrategy, similarityType, results);
            }
        }
    }


    //==========================================================================================
    //============================ Plane Sweep for Recursive Traversal ==========================
    //==========================================================================================

    /**
      * Processes pairs of internal nodes using a plane-sweep algorithm for efficient spatial join.
      * This method implements a plane-sweep strategy to reduce the number of comparisons needed
      * when joining internal nodes of the IR-tree. It sorts nodes by their x-coordinates and
      * maintains an active set of nodes while sweeping through the space.
      *
      * <p>Key features:
      * <ul>
      *   <li>Uses plane-sweep algorithm to reduce comparison complexity</li>
      *   <li>Applies early pruning based on spatial and textual thresholds</li>
      *   <li>Handles self-join scenarios efficiently</li>
      *   <li>Maintains active node sets for both input nodes</li>
      * </ul>
      *
      * @param nodeX First internal node to process in the join operation
      * @param nodeY Second internal node to process in the join operation
      * @param invertedFile Document index for calculating textual relevance scores
      * @param query Query parameters containing keywords and their weights
      * @param spatialThreshold Maximum allowed spatial distance between node pairs
      * @param textualThreshold Minimum required textual similarity between node pairs
      * @param thresholdPolicy Strategy for applying thresholds (STRICT or COMBINED_COST)
      * @param joinStrategy Algorithm strategy for joining nodes (PLANE_SWEEP or NONE)
      * @param results Collection to store matching pairs that satisfy all criteria
      */
    private void processInternalNodesWithPlainSweep(Node nodeX, Node nodeY, IDocumentIndex invertedFile, SKJoinQuery query,
                                                    float spatialThreshold, float textualThreshold,
                                                    ThresholdPolicy thresholdPolicy, JoinStrategy joinStrategy,
                                                    SimilarityType similarityType, List<SKJoinQuery.Result> results) {

        // Pre-calculate textual relevance scores once if textual filtering is needed
        HashMap<Integer, Double> relevanceScores = null;
        if (textualThreshold > 0) {
            relevanceScores = (numberOfClusters > 0)
                    ? invertedFile.calculateTextualRelevancyClusterEnhance(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType)
                    : invertedFile.calculateTextualRelevancy(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.getKeywords(), query.getKeywordWeights(), similarityType);

            // Early exit if no textual relevance found
            if (relevanceScores == null || relevanceScores.isEmpty()) {
                return;
            }
        }

        // Apply plane-sweep algorithm to find spatial candidates efficiently
        final List<CandidatePair> candidates = generatePlaneSweepJoin(nodeX, nodeY, spatialThreshold,
                textualThreshold, relevanceScores);

        final boolean isLeafEntry = nodeX.isLeaf();

        // Process each candidate pair recursively
        for (final CandidatePair candidate : candidates) {
            final double combinedScore = combinedScore(candidate.spatialDistance, candidate.textualUpperBound);

            final NNEntryPair entryPair = new NNEntryPair(
                    new RtreeEntry(candidate.childIdX, isLeafEntry),
                    new RtreeEntry(candidate.childIdY, isLeafEntry),
                    candidate.spatialDistance,
                    candidate.textualUpperBound,
                    combinedScore);

            selfJoinSKQueryRecursiveTraversal(entryPair, invertedFile, query,
                    spatialThreshold, textualThreshold, thresholdPolicy, joinStrategy, similarityType, results);
        }
    }


    /**
      * Applies the plane-sweep algorithm to efficiently find candidate pairs of nodes for recursive traversal.
      * The algorithm sorts nodes by x-coordinate and maintains an active set while sweeping through space,
      * reducing the number of comparisons needed compared to nested loops.
      *
      * @param nodeX First node to process in the plane-sweep algorithm
      * @param nodeY Second node to process in the plane-sweep algorithm
      * @param spatialThreshold Maximum allowed spatial distance between node pairs
      * @param textualThreshold Minimum required textual similarity between node pairs
      * @param relevanceScores Pre-calculated textual relevance scores for node entries
      * @return List of candidate pairs that satisfy the spatial and textual thresholds
      */
    private List<CandidatePair> generatePlaneSweepJoin(
            Node nodeX, Node nodeY,
            float spatialThreshold, float textualThreshold,
            HashMap<Integer, Double> relevanceScores) {

        List<CandidatePair> candidates = new ArrayList<>();
        final boolean isSelfJoin = nodeX.getIdentifier() == nodeY.getIdentifier();

        // Pre-size collections based on node entries
        final int nodeXSize = nodeX.getNodeEntries().size();
        final int nodeYSize = nodeY.getNodeEntries().size();
        List<SweepEvent> events = new ArrayList<>(nodeXSize + nodeYSize);

        // Add events for nodeX children
        for (Map.Entry<Integer, NodeEntry> entry : nodeX.getNodeEntries().entrySet()) {
            events.add(new SweepEvent(entry.getKey(), entry.getValue().getMBR(), 1));
        }

        // Add events for nodeY children
        for (Map.Entry<Integer, NodeEntry> entry : nodeY.getNodeEntries().entrySet()) {
            events.add(new SweepEvent(entry.getKey(), entry.getValue().getMBR(), 2));
        }

        // Sort by x-coordinate for sweep line algorithm
        events.sort(Comparator.comparingDouble(e -> e.mbr.getMBR().getMinX()));

        // Use ArrayLists with initial capacity for better performance
        List<SweepEvent> activeX = new ArrayList<>(nodeXSize);
        List<SweepEvent> activeY = new ArrayList<>(nodeYSize);

        for (SweepEvent event : events) {
            final double currentMinX = event.mbr.getMBR().getMinX();
            final double pruneThreshold = currentMinX - spatialThreshold;

            // Process event based on source node
            if (event.source == 1) {
                // Check nodeX event against all active nodeY events
                for (SweepEvent activeEventY : activeY) {
                    CandidatePair candidate = createCandidateIfValid(
                        event, activeEventY, isSelfJoin,
                        spatialThreshold, textualThreshold, relevanceScores);
                    if (candidate != null) {
                        candidates.add(candidate);
                    }
                }
                activeX.add(event);
            } else {
                // Check nodeY event against all active nodeX events
                for (SweepEvent activeEventX : activeX) {
                    CandidatePair candidate = createCandidateIfValid(
                        activeEventX, event, isSelfJoin,
                        spatialThreshold, textualThreshold, relevanceScores);
                    if (candidate != null) {
                        candidates.add(candidate);
                    }
                }
                activeY.add(event);
            }

            // Efficiently prune events outside the sweep window
            // Remove events whose maxX is less than the prune threshold
            activeX.removeIf(e -> e.mbr.getMBR().getMaxX() < pruneThreshold);
            activeY.removeIf(e -> e.mbr.getMBR().getMaxX() < pruneThreshold);
        }

        return candidates;
    }


    /**
     * Creates a candidate pair if the spatial and textual conditions are met.
     * This method checks if the two events are within the spatial threshold
     * and if their textual relevance scores meet the required threshold.
     *
     * @param eventX First sweep event
     * @param eventY Second sweep event
     * @param isSelfJoin Flag indicating if this is a self-join operation
     * @param spatialThreshold Maximum allowed spatial distance
     * @param textualThreshold Minimum required textual similarity
     * @param relevanceScores Pre-calculated relevance scores for textual filtering
     * @return CandidatePair if valid, null otherwise
     */
    private CandidatePair createCandidateIfValid(
            SweepEvent eventX, SweepEvent eventY, boolean isSelfJoin,
            float spatialThreshold, float textualThreshold,
            HashMap<Integer, Double> relevanceScores) {

        // Skip duplicate pairs in self-join
        if (isSelfJoin && eventX.childId > eventY.childId) {
            return null;
        }

        // Calculate spatial distance
        final double spatialDistance = eventX.mbr.getMinimumDistance(eventY.mbr);
        if (spatialDistance > spatialThreshold) {
            return null;
        }

        // Calculate textual upper bound
        double textualUpperBound = 1.0;
        if (textualThreshold > 0 && relevanceScores != null) {
            final double scoreX = relevanceScores.getOrDefault(eventX.childId, 0.0);
            final double scoreY = relevanceScores.getOrDefault(eventY.childId, 0.0);
            textualUpperBound = Math.min(scoreX, scoreY);

            if (textualUpperBound < textualThreshold) {
                return null; // Early exit if textual threshold is not met
            }
        }

        return new CandidatePair(eventX.childId, eventY.childId, spatialDistance, textualUpperBound);
    }

    /**
     * Helper class for candidate pairs from plane-sweep.
     */
    private static class CandidatePair {
        final int childIdX;
        final int childIdY;
        final double spatialDistance;
        final double textualUpperBound;

        CandidatePair(int childIdX, int childIdY, double spatialDistance, double textualUpperBound) {
            this.childIdX = childIdX;
            this.childIdY = childIdY;
            this.spatialDistance = spatialDistance;
            this.textualUpperBound = textualUpperBound;
        }
    }

    /**
     * Helper class for sweep events used in the plane-sweep algorithm.
     * This class encapsulates the child ID, MBR, and source node information
     * to facilitate efficient processing of spatial joins.
     */
    private static class SweepEvent implements Comparable<SweepEvent> {
        final int childId;
        final IShape mbr;
        final int source; // 1 for nodeX, 2 for nodeY

        SweepEvent(int childId, IShape mbr, int source) {
            this.childId = childId;
            this.mbr = mbr;
            this.source = source;
        }

        @Override
        public int compareTo(SweepEvent other) {
            int cmp = Double.compare(this.mbr.getMBR().getMinX(), other.mbr.getMBR().getMinX());
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(this.childId, other.childId);
            if (cmp != 0) {
                return cmp;
            }
            return Integer.compare(this.source, other.source);
        }

        public static  Comparator<SweepEvent> byMinX() {
            return Comparator.<SweepEvent>comparingDouble(e -> e.mbr.getMBR().getMinX())
                    .thenComparingInt(e -> e.childId)
                    .thenComparingInt(e -> e.source);
        }
    }


    //==========================================================================================
    //====================== (Legacy) Location-based Keyword Top-k Queries =====================
    //==========================================================================================

    /**
     * Performs a Location-based Keyword Top-k (LKT) query to find the k nearest objects that match both spatial
     * and keyword criteria. This algorithm uses a best-first traversal strategy with a priority queue to efficiently
     * process both spatial proximity and keyword relevance simultaneously.
     *
     * <p>The algorithm combines spatial distance and keyword relevance using a weighted scoring function:
     * - Spatial score is normalized by the maximum distance in the dataset
     * - Keyword relevance is calculated using the inverted file index
     * - Final score is computed using alphaDistribution parameter to balance spatial and textual relevance
     *
     * @param invertedFile The inverted file index that stores keyword information for each node
     * @param query The query object containing both the spatial location and keywords
     * @param topk The number of nearest neighbors to return
     * @return List of results sorted by ascending combined cost (best matches first)
     */
    public List<SKNNQuery.Result> lkt(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
        // Priority queue for best-first traversal based on combined cost
        PriorityQueue<NNEntry> queue = new PriorityQueue<>();
        queue.add(new NNEntry(new RtreeEntry(rootID, false), 0.0));

        List<SKNNQuery.Result> results = new ArrayList<>();
        int resultsFound = 0;
        double kthDistance = Double.MAX_VALUE;

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry currentEntry = queue.poll();
            RtreeEntry rtreeEntry = (RtreeEntry) currentEntry.entry;

            numOfVisitedNodes++;

            if (rtreeEntry.isLeafEntry) {
                // This is a data object (POI)
                // Add to results and update threshold
                results.add(new SKNNQuery.Result(
                        rtreeEntry.getIdentifier(),
                        currentEntry.getIrCost(),
                        currentEntry.getSpatialCost()
                ));
                resultsFound++;
                kthDistance = currentEntry.getSpatialCost();
            } else {
                // Process internal node
                Node node = readNode(rtreeEntry.getIdentifier());

                // Load inverted file and get rankings
                HashMap<Integer, Double> relevanceScores = (numberOfClusters != 0)
                        ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.getKeywords(), query.getKeywordWeights())
                        : invertedFile.rankingSum(node.getIdentifier(), (ArrayList<Integer>) query.getKeywords(), query.getKeywordWeights());

                // Process each child node using TreeMap structure
                for (Map.Entry<Integer, NodeEntry> nodeEntryPair : node.getNodeEntries().entrySet()) {
                    int childId = nodeEntryPair.getKey();
                    NodeEntry nodeEntry = nodeEntryPair.getValue();

                    // Skip if no IR score available (no textual relevance)
                    Double irScore = relevanceScores.get(childId);
                    if (irScore == null) {
                        continue;
                    }

                    // Create entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate combined score using both spatial and textual measures
                    double spatialDistance = nodeEntry.getMBR().getMinimumDistance(query.getLocation());
                    double combinedScore = combinedScore(spatialDistance, irScore);

                    // Add to queue for further processing
                    queue.add(new NNEntry(childEntry, combinedScore));
                }
            }
        }

        // Sort results by combined score (best first)
        Collections.sort(results);
        return results;
    }


    //==========================================================================================
    //============================= Auxiliary Methods ==========================================
    //==========================================================================================

    /**
     * Calculates costs for all queries against all children of a node.
     * This method efficiently computes both spatial and textual relevance scores
     * by minimizing redundant operations and using batch processing where possible.
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param queries List of queries containing locations and keywords
     * @param node The current node whose children are being evaluated
     * @return Map from child index to list of costs (one per query)
     */
    private HashMap<Integer, List<Cost>> calculateQueryCosts(IDocumentIndex invertedFile, List<Query> queries, Node node) {
        int numChildren = node.getNodeEntriesSize();
        if (numChildren == 0 || queries.isEmpty()) {
            return new HashMap<>(); // Early return for edge cases
        }

        // Result container: child index -> list of costs (one per query)
        HashMap<Integer, List<Cost>> costs = new HashMap<>(numChildren);

        // Pre-fetch all child data to avoid repeated method calls
        List<Integer> childIds = new ArrayList<>(node.getNodeEntries().keySet());
        List<IShape> childMBRs = new ArrayList<>(numChildren);

        // Initialize data structures
        for (int i = 0; i < numChildren; i++) {
            int childId = childIds.get(i);
            childMBRs.add(node.getNodeEntries().get(childId).getMBR());
            costs.put(i, new ArrayList<>(queries.size()));
        }

        // Process each query
        for (Query query : queries) {
            // Get textual similarity scores for current query (indexed by child ID)
            HashMap<Integer, Double> similarities = (numberOfClusters != 0)
                    ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.getKeywords(), query.getKeywordWeights())
                    : invertedFile.rankingSum(node.getIdentifier(), query.getKeywords(), query.getKeywordWeights());

            // Calculate costs for each child
            for (int childIdx = 0; childIdx < numChildren; childIdx++) {
                int childId = childIds.get(childIdx);
                IShape childMBR = childMBRs.get(childIdx);

                // Get textual relevance score (default 0 if no match)
                double irScore = similarities.getOrDefault(childId, 0.0);

                // Calculate spatial distance and combined score
                double spatialCost = childMBR.getMinimumDistance(query.getLocation());
                double combinedCost = combinedScore(spatialCost, irScore);

                // Store results
                costs.get(childIdx).add(new Cost(irScore, spatialCost, combinedCost));
            }
        }

        return costs;
    }


    /**
     * Calculates a combined score that balances spatial proximity and keyword relevance.
     * Lower scores indicate better matches (closer to the query point and more textually relevant).
     *
     * @param spatial Spatial distance between query location and indexed object
     * @param ir Information retrieval relevance score, where higher values (0-1) indicate better keyword matches
     * @return Combined score between 0 and 1, with lower values indicating better overall relevance
     */
    public double combinedScore(double spatial, double ir) {
        // Pre-computed alpha complement to avoid repeated subtraction
        final double alphaComplement = 1.0 - alphaDistribution;

        // Normalize spatial cost using maximum dataset distance
        double spatialCost = spatial / datasetParameters.maxEuclideanDistance;
        // Clamp to [0,1] only if needed (avoids unnecessary Math.min/max calls)
        if (spatialCost > 1.0) spatialCost = 1.0;
        else if (spatialCost < 0.0) spatialCost = 0.0;

        // Convert IR score to cost with similar optimization
        double keywordMismatchCost = 1.0 - ir;
        if (keywordMismatchCost > 1.0) keywordMismatchCost = 1.0;
        else if (keywordMismatchCost < 0.0) keywordMismatchCost = 0.0;

        // Combine costs using pre-computed alpha complement
        return alphaDistribution * spatialCost + alphaComplement * keywordMismatchCost;
    }

    public HashMap<Integer, Double> calculatePairTextualRelevancy(int objectId1, int objectId2, IDocumentIndex invertedFile, List<Integer> keywords, List<Double> keywordWeights, SimilarityType similarityType) {
        if (numberOfClusters > 0) {
            return invertedFile.calculateTextualRelevancyClusterEnhance(objectId1, objectId2, keywords, keywordWeights, similarityType);
        } else {
            return invertedFile.calculateTextualRelevancy(objectId1, objectId2, keywords, keywordWeights, similarityType);
        }
    }

    /**
     * Returns the number of nodes visited during the last query operation.
     * This is useful for performance analysis and comparing different query algorithms.
     *
     * @return The count of nodes that were accessed during query processing
     */
    @Override
    public int getVisitedNodes() {
        return numOfVisitedNodes;
    }


    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();

        // Append basic tree parameters
        sb.append("Dimension: ").append(dimension).append('\n')
                .append("Fill factor: ").append(fillFactor).append('\n')
                .append("Index capacity: ").append(indexCapacity).append('\n')
                .append("Leaf capacity: ").append(leafCapacity).append('\n');

        // Append R*-tree specific parameters if applicable
        if (treeVariant == SpatialIndex.RtreeVariantRstar) {
            sb.append("Near minimum overlap factor: ").append(nearMinimumOverlapFactor).append('\n')
                    .append("Reinsert factor: ").append(reinsertFactor).append('\n')
                    .append("Split distribution factor: ").append(splitDistributionFactor).append('\n')
                    .append("Alpha distribution: ").append(alphaDistribution).append('\n');
        }

        // Append IRTree specific parameters
        sb.append("Number of clusters: ").append(numberOfClusters).append('\n')
                .append("Tree variant: ").append(treeVariant).append('\n');

        // Calculate and append utilization percentage, avoiding division by zero
        long leafNodes = stats.getNumberOfNodesInLevel(0);
        String utilization = (leafNodes > 0)
                ? String.format("%.1f%%", 100.0 * stats.getNumberOfData() / ((double) leafNodes * leafCapacity))
                : "N/A";
        sb.append("Utilization: ").append(utilization).append('\n')
                .append(stats);

        return sb.toString();
    }

    public String printTreeStructure() {
        StringBuilder sb = new StringBuilder();
        sb.append("Tree Structure:\n");
        sb.append("==============\n");

        if (rootID == -1) {
            sb.append("Empty tree\n");
            return sb.toString();
        }

        // Use BFS to traverse tree level by level
        Queue<Integer> nodeQueue = new LinkedList<>();
        nodeQueue.offer(rootID);

        int currentLevel = -1;

        while (!nodeQueue.isEmpty()) {
            int nodeId = nodeQueue.poll();
            Node node = readNode(nodeId);
            int level = node.getLevel();

            // Print level header when we enter a new level
            if (level != currentLevel) {
                currentLevel = level;
                sb.append("\nLevel ").append(level).append(":\n");
                sb.append("--------\n");
            }

            sb.append("Node ID: ").append(nodeId);
            sb.append(" (").append(node.isLeaf() ? "Leaf" : "Internal").append(")");
            sb.append(" Children: ").append(node.getNodeEntriesSize());
            sb.append("\n");

            // Print children information using new TreeMap structure
            int childIndex = 0;
            for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                Integer entryId = entry.getKey();
                NodeEntry nodeEntry = entry.getValue();

                sb.append("  Child[").append(childIndex).append("]: ID=").append(entryId);

                if (node.isLeaf()) {
                    // For leaf nodes, show data object MBR
                    Region dataMBR = nodeEntry.getMBR();
                    sb.append(" DataMBR=").append(dataMBR);

                    // Show document information if available
                    if (nodeEntry.getDocument() != null && !nodeEntry.getDocument().isEmpty()) {
                        sb.append(" Documents=").append(nodeEntry.getDocument().size());
                    }
                } else {
                    // For internal nodes, show child MBR and add to queue for next level
                    Region childMBR = nodeEntry.getMBR();
                    sb.append(" MBR=").append(childMBR);

                    // Show document information if available
                    if (nodeEntry.getDocument() != null && !nodeEntry.getDocument().isEmpty()) {
                        sb.append(" Documents=").append(nodeEntry.getDocument().size());
                    }

                    nodeQueue.offer(entryId);
                }
                sb.append("\n");
                childIndex++;
            }
            sb.append("\n");
        }

        return sb.toString();
    }


    //==========================================================================================
    //============================== Internal Classes ==========================================
    //==========================================================================================

    /**
     * Comparator that orders AggregateSKNNQuery.Result objects by decreasing combined cost.
     * This creates a max-heap where the object with the highest cost is at the top,
     * making it efficient to remove the worst result when the queue is full.
     */
    private static class WorstFirstNNEntryComparator implements Comparator<AggregateSKNNQuery.Result> {
        @Override
        public int compare(AggregateSKNNQuery.Result n1, AggregateSKNNQuery.Result n2) {
            // Compare in reverse order (highest cost first)
            return Double.compare(n2.getAggregateCost().getCombinedCost(), n1.getAggregateCost().getCombinedCost());
        }
    }

}

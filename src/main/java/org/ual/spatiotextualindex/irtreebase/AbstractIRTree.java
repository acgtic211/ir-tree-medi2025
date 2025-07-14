package org.ual.spatiotextualindex.irtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import org.ual.documentindex.IDocumentIndex;
import org.ual.query.Query;
import org.ual.querytype.AggregateSKNNQuery;
import org.ual.querytype.SKJoinQuery;
import org.ual.querytype.SKNNQuery;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtree.RefactoredRTree;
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
 * @see RefactoredRTree
 * @see ISpatioTextualIndex
 * @see IDocumentIndex
 */
public abstract class AbstractIRTree extends RefactoredRTree implements ISpatioTextualIndex {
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
     * @see RefactoredRTree#registerSubclassDefaultValues()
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
                    pruningThreshold = candidateResults.peek().aggregateCost.getCombinedCost();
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
                    selectedQueryIds.add(sgnnkQuery.queries.get(queryIndex).id);
                    selectedQueryWeights.add(sgnnkQuery.queries.get(queryIndex).weight);
                }

                // Calculate aggregate cost for the selected subgroup
                Cost aggregateCost = sgnnkQuery.aggregator.getAggregateValue(selectedQueryCosts, selectedQueryWeights);

                if (currentNode.getLevel() == 0) {  // Leaf node - data entry
                    // Add to candidate results and remove worst entry
                    candidateResults.add(new AggregateSKNNQuery.Result(childId, aggregateCost, selectedQueryIds));
                    candidateResults.poll();
                    assert candidateResults.peek() != null;
                    pruningThreshold = candidateResults.peek().aggregateCost.getCombinedCost();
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
                allQueryIds.add(query.id);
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
                        selectedQueryIds.add(sgnnkQuery.queries.get(queryIndex).id);
                        selectedWeights.add(sgnnkQuery.queries.get(queryIndex).weight);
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
                    double pruningThreshold = subgroupResults.get(subgroupSize).peek().aggregateCost.getCombinedCost();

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
                    selectedQueryIds.add(sgnnkQuery.queries.get(queryIndex).id);
                }

                // Initialize aggregator and accumulate first (subGroupSize-1) queries
                sgnnkQuery.aggregator.initializeAccumulator();
                for (int i = 0; i < sgnnkQuery.subGroupSize - 1; i++) {
                    int queryIndex = sortedQueryIndices.get(i);
                    sgnnkQuery.aggregator.accumulate(selectedQueryCosts.get(i),
                            sgnnkQuery.queries.get(queryIndex).weight);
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
                            sgnnkQuery.queries.get(queryIndex).weight);

                    // Get the current subgroup's aggregate cost
                    Cost aggregateCost = sgnnkQuery.aggregator.getAccumulatedValue();
                    allSubgroupCosts.add(aggregateCost);

                    // Get the current subgroup size and its results queue
                    int subgroupSize = i + 1;
                    PriorityQueue<AggregateSKNNQuery.Result> subgroupQueue = subgroupResults.get(subgroupSize);
                    List<Integer> subgroupQueryIds = selectedQueryIds.subList(0, subgroupSize);

                    // Check if this result improves the current top-k
                    assert subgroupQueue.peek() != null;
                    if (aggregateCost.getCombinedCost() < subgroupQueue.peek().aggregateCost.getCombinedCost()) {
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
                if (radius < currentEntry.getSpatialCost()) {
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
                        (ArrayList<Integer>) query.keywords
                );

                // Process each child entry in the node using TreeMap
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    int childId = entry.getKey();
                    NodeEntry nodeEntry = entry.getValue();

                    // Check if child matches all keywords
                    Integer matchCount = keywordMatchCounts.get(childId);
                    if (matchCount == null || matchCount < query.keywords.size()) {
                        continue; // Skip nodes that don't contain all keywords
                    }

                    // Create appropriate entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate minimum distance to child node and add to queue
                    double minDistance = nodeEntry.getMBR().getMinimumDistance(query.location);
                    searchQueue.add(new NNEntry(childEntry, minDistance));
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
    public List<SKNNQuery.Result> booleanKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
        // Priority queue for best-first traversal based on minimum distance
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());

        // Start search from root node
        queue.add(new NNEntry(new RtreeEntry(rootID, false), 0.0));
        List<SKNNQuery.Result> results = new ArrayList<>();

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry current = queue.poll();
            RtreeEntry rtreeEntry = (RtreeEntry) current.entry;

            if (rtreeEntry.isLeafEntry) {
                // This is a data object - add to results
                results.add(new SKNNQuery.Result(current.entry.getIdentifier(), current.getSpatialCost()));
            } else {
                // Process internal node
                Node node = readNode(rtreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Get keyword filter for all children of this node
                HashMap<Integer, Integer> filter = invertedFile.booleanFilter(
                        node.getIdentifier(),
                        (ArrayList<Integer>) query.keywords
                );

                // Process each child of the current node
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    int childId = entry.getKey();
                    NodeEntry nodeEntry = entry.getValue();

                    // Check if child contains all keywords
                    Integer matchCount = filter.get(childId);
                    if (matchCount == null || matchCount < query.keywords.size()) {
                        continue; // Skip nodes that don't contain all keywords
                    }

                    // Create appropriate entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate minimum distance to child node and add to queue
                    double minDistance = nodeEntry.getMBR().getMinimumDistance(query.location);
                    queue.add(new NNEntry(childEntry, minDistance));
                }
            }
        }

        // Sort results by increasing distance
        Collections.sort(results);
        return results;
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
    public List<SKNNQuery.Result> topkKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
        // Initialize priority queue for best-first traversal
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());
        // Start search from root node
        queue.add(new NNEntry(new RtreeEntry(rootID, false), 0.0));

        // Track results and current distance threshold
        List<SKNNQuery.Result> results = new ArrayList<>();
        int resultsFound = 0;
        double distanceThreshold = Double.MAX_VALUE;

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry currentEntry = queue.poll();
            RtreeEntry rtreeEntry = (RtreeEntry) currentEntry.entry;

            numOfVisitedNodes++;

            if (rtreeEntry.isLeafEntry) {
                // This is a data object (POI)
                // Early termination check - either we have enough results or distance exceeds threshold
                if (resultsFound >= topk || currentEntry.getSpatialCost() > distanceThreshold) {
                    break;
                }

                // Add to results and update threshold
                results.add(new SKNNQuery.Result(
                        rtreeEntry.getIdentifier(),
                        currentEntry.getIrCost(),
                        currentEntry.getSpatialCost()
                ));
                resultsFound++;
                distanceThreshold = currentEntry.getSpatialCost();
            } else {
                // Process internal node
                Node node = readNode(rtreeEntry.getIdentifier());

                // Load inverted file for current node
                //invertedFile.load(node.getIdentifier());

                // Get keyword relevance scores for all children
                HashMap<Integer, Double> relevanceScores = (numberOfClusters != 0)
                        ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.keywords, query.keywordWeights)
                        : invertedFile.rankingSum(node.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                // Process each child node
                for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                    int childId = entry.getKey();
                    NodeEntry nodeEntry = entry.getValue();

                    // Skip if no IR score available (no textual relevance)
                    Double irScore = relevanceScores.get(childId);
                    if (irScore == null) {
                        continue;
                    }

                    // Create entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate combined score using both spatial and textual measures
                    double spatialDistance = nodeEntry.getMBR().getMinimumDistance(query.location);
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
    //====================================== JOIN SK Queries ===================================
    //==========================================================================================


    private float adjustTextualThreshold(float originalThreshold, int keywordCount) {
        // Reduce threshold as keyword count increases
        float adjustmentFactor = Math.max(0.1f, 1.0f / (float) Math.sqrt(keywordCount)); // 0,3f - 1.0f
        return originalThreshold * adjustmentFactor;
    }

    // TODO: IMPORTANT: Change method call in QueryLogic, line 599, to swap methods

    /**
     * Performs a self-join SK query using a best-first traversal approach.
     * This algorithm finds pairs of objects that satisfy both spatial and textual thresholds.
     *
     * <p>Key features:
     * <ul>
     *   <li>Uses a priority queue for best-first traversal</li>
     *   <li>Applies pruning based on combined spatial and textual costs</li>
     *   <li>Avoids duplicates by tracking processed pairs</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param query SKJoinQuery object containing keywords and thresholds
     * @param spatialThreshold Spatial distance threshold
     * @param textualThreshold Textual relevance threshold
     * @return List of results containing pairs of object IDs and their costs
     */
    @Override
    public List<SKJoinQuery.Result> selfJoinSKQueryBestFirst(IDocumentIndex invertedFile, SKJoinQuery query,
                                                             float spatialThreshold, float textualThreshold,
                                                             boolean adjustTextualThreshold) {
        // Initialize priority queue for best-first traversal
        PriorityQueue<NNEntryPair> queue = new PriorityQueue<>(new NNEntryPairComparator());
        queue.add(new NNEntryPair(new RtreeEntry(rootID, false), new RtreeEntry(rootID, false), 0.0, 0.0, 0.0));

        // Track results and threshold
        List<SKJoinQuery.Result> results = new ArrayList<>();
        float adjustedTextualThreshold = (adjustTextualThreshold)? adjustTextualThreshold(textualThreshold, query.keywords.size()) : textualThreshold;
        double combinedThreshold = combinedScore(spatialThreshold, adjustedTextualThreshold);
        logger.debug("Combined Threshold: {}", combinedThreshold);

        // Set for tracking processed pairs to avoid duplicates
        Set<Integer> processedPairs = new HashSet<>();

        while (!queue.isEmpty()) {
            NNEntryPair currentEntry = queue.poll();
            RtreeEntry rtreeEntry1 = currentEntry.entry1;
            RtreeEntry rtreeEntry2 = currentEntry.entry2;

            // Early rejection based on combined threshold
            if (currentEntry.combinedCost > combinedThreshold) {
                continue;
            }

            // Check leaf entries (actual data objects)
            if (rtreeEntry1.isLeafEntry && rtreeEntry2.isLeafEntry) {
                int id1 = rtreeEntry1.getIdentifier();
                int id2 = rtreeEntry2.getIdentifier();

                // Skip self-joins and pairs with invalid scores
                if (id1 == id2 || currentEntry.combinedCost == 0.0 ||
                        currentEntry.spatialCost > spatialThreshold ||
                        currentEntry.textualCost < adjustedTextualThreshold) {
                    continue;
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
            } else {
                // Process internal nodes
                Node node1 = readNode(rtreeEntry1.getIdentifier());
                Node node2 = readNode(rtreeEntry2.getIdentifier());
                numOfVisitedNodes += 2;

                HashMap<Integer, Double> relevanceScores = null;

                if (textualThreshold > 0) {
                    // Calculate textual similarity bounds for the pair of nodes
                    if (numberOfClusters > 0) {
                        relevanceScores = invertedFile.calculateTextualRelevancyClusterEnhance(
                                node1.getIdentifier(), node2.getIdentifier(), query.keywords, query.keywordWeights);
                    } else {
                        // Use standard relevance calculation
                        relevanceScores = invertedFile.calculateTextualRelevancy(
                                node1.getIdentifier(), node2.getIdentifier(), query.keywords, query.keywordWeights);
                    }

                    // Early exit if either node has no relevant keywords
                    if (relevanceScores == null || relevanceScores.isEmpty()) {
                        continue;
                    }
                }

                // Generate all potential pairs between children of node1 and node2
                // Convert nodeEntries to lists for iteration
                List<Map.Entry<Integer, NodeEntry>> entries1 = new ArrayList<>(node1.getNodeEntries().entrySet());
                List<Map.Entry<Integer, NodeEntry>> entries2 = new ArrayList<>(node2.getNodeEntries().entrySet());

                for (Map.Entry<Integer, NodeEntry> entry1 : entries1) {
                    int childId1 = entry1.getKey();
                    Region mbr1 = entry1.getValue().getMBR();

                    for (Map.Entry<Integer, NodeEntry> entry2 : entries2) {
                        int childId2 = entry2.getKey();
                        Region mbr2 = entry2.getValue().getMBR();

                        // Skip redundant pairs (when at same level)
                        if (node1 == node2 && childId1 >= childId2) {
                            continue;
                        }

                        // Calculate spatial distance first (cheaper operation)
                        double spatialDistance = mbr1.getMinimumDistance(mbr2);

                        // Skip if distance exceeds threshold
                        if (spatialDistance > spatialThreshold) {
                            continue;
                        }

                        // Calculate textual similarity
                        double textualSimilarity = 1.0;
                        if (adjustedTextualThreshold > 0) {
                            double irScore = Math.min(relevanceScores.getOrDefault(childId1, 0.0),
                                    relevanceScores.getOrDefault(childId2, 0.0));

                            // Skip if either child has no textual relevance
                            if (irScore <= 0) {
                                continue;
                            }

                            textualSimilarity = irScore;

                            // Skip if textual similarity doesn't meet threshold
                            if (textualSimilarity < adjustedTextualThreshold) {
                                continue;
                            }
                        }

                        // Calculate combined score only if both criteria pass
                        double combinedScore = combinedScore(spatialDistance, textualSimilarity);

                        // Final threshold check
                        if (combinedScore > combinedThreshold) {
                            continue;
                        }

                        // Create entries based on node level
                        boolean isLeafEntry1 = node1.getLevel() == 0;
                        boolean isLeafEntry2 = node2.getLevel() == 0;
                        RtreeEntry childEntry1 = new RtreeEntry(childId1, isLeafEntry1);
                        RtreeEntry childEntry2 = new RtreeEntry(childId2, isLeafEntry2);

                        // Add to queue for further processing
                        queue.add(new NNEntryPair(childEntry1, childEntry2, spatialDistance,
                                textualSimilarity, combinedScore));
                    }
                }
            }
        }

        // Sort results by combined score (best first)
        Collections.sort(results, Collections.reverseOrder());
        System.out.println("Number of results: " + results.size());
        return results;
    }



    //==========================================================================================
    //=================================== Testing PlainSweep Methods ===========================
    //==========================================================================================
    public List<SKJoinQuery.Result> selfJoinSKQueryTestWithPlainSweep(IDocumentIndex invertedFile, SKJoinQuery query,
                                                                      float spatialThreshold, float textualThreshold,
                                                                      boolean adjustTextualThreshold) {
        // Initialize priority queue for best-first traversal
        PriorityQueue<NNEntryPair> queue = new PriorityQueue<>(new NNEntryPairComparator());
        queue.add(new NNEntryPair(new RtreeEntry(rootID, false), new RtreeEntry(rootID, false), 0.0, 0.0, 0.0));

        // Track results and threshold
        List<SKJoinQuery.Result> results = new ArrayList<>();
        double adjustedTextualThreshold = (adjustTextualThreshold)? adjustTextualThreshold(textualThreshold, query.keywords.size()): textualThreshold;
        double combinedThreshold = combinedScore(spatialThreshold, adjustedTextualThreshold);
        logger.debug("Combined Threshold: {}", combinedThreshold);

        // Set for tracking processed pairs to avoid duplicates
        //Set<String> processedPairs = new HashSet<>();
        Set<Integer> processedPairs = new HashSet<>();

        while (!queue.isEmpty()) {
            NNEntryPair currentEntry = queue.poll();
            RtreeEntry rtreeEntry1 = currentEntry.entry1;
            RtreeEntry rtreeEntry2 = currentEntry.entry2;

            // Early rejection based on combined threshold
            if (currentEntry.combinedCost > combinedThreshold) {
                continue;
            }

            // Check leaf entries (actual data objects)
            if (rtreeEntry1.isLeafEntry && rtreeEntry2.isLeafEntry) {
                int id1 = rtreeEntry1.getIdentifier();
                int id2 = rtreeEntry2.getIdentifier();

                // Skip self-joins and pairs with invalid scores
                if (id1 == id2 || currentEntry.combinedCost == 0.0 ||
                        currentEntry.spatialCost > spatialThreshold ||
                        currentEntry.textualCost < adjustedTextualThreshold) {
                    continue;
                }

                // Create a unique key for this pair to avoid duplicates
                //String pairKey = id1 < id2 ? id1 + ":" + id2 : id2 + ":" + id1;
                int pairKey = Objects.hash(Math.min(id1, id2), Math.max(id1, id2));

                if (processedPairs.contains(pairKey)) {
                    continue;
                }
                processedPairs.add(pairKey);

                // Add valid pair to results
                results.add(new SKJoinQuery.Result(id1, id2, currentEntry.spatialCost,
                        currentEntry.textualCost, currentEntry.combinedCost));

                numOfVisitedNodes++;
            } else {
                // Process internal nodes
                Node node1 = readNode(rtreeEntry1.getIdentifier());
                Node node2 = readNode(rtreeEntry2.getIdentifier());
                numOfVisitedNodes += 2;

                HashMap<Integer, Double> relevanceScores = null;

                if (adjustedTextualThreshold > 0) {
                    // Calculate textual similarity bounds for the pair of nodes
                    if (numberOfClusters > 0) {
                        relevanceScores = invertedFile.calculateTextualRelevancyClusterEnhance(
                                node1.getIdentifier(), node2.getIdentifier(), query.keywords, query.keywordWeights);
                    } else {
                        // Use standard relevance calculation
                        relevanceScores = invertedFile.calculateTextualRelevancy(
                                node1.getIdentifier(), node2.getIdentifier(), query.keywords, query.keywordWeights);
                    }

                    // Early exit if either node has no relevant keywords
                    if (relevanceScores == null || relevanceScores.isEmpty()) {
                        continue;
                    }
                }

                // Apply plane-sweep algorithm for efficient spatial join processing
                List<SKJoinQuery.Result> candidatePairs = planeSweepJoin(node1, node2, spatialThreshold,
                        (float) adjustedTextualThreshold, relevanceScores, query);

                // Process candidate pairs from plane-sweep
                for (SKJoinQuery.Result candidate : candidatePairs) {
                    // Calculate combined score
                    double combinedScore = combinedScore(candidate.spatialCost, candidate.textualCost);

                    // Final threshold check
                    if (combinedScore > combinedThreshold) {
                        continue;
                    }

                    // Create entries based on node level
                    boolean isLeafEntry1 = node1.getLevel() == 0;
                    boolean isLeafEntry2 = node2.getLevel() == 0;
                    RtreeEntry childEntry1 = new RtreeEntry(candidate.getPairId1(), isLeafEntry1);
                    RtreeEntry childEntry2 = new RtreeEntry(candidate.getPairId2(), isLeafEntry2);

                    // Add to queue for further processing
                    queue.add(new NNEntryPair(childEntry1, childEntry2, candidate.spatialCost,
                            candidate.textualCost, combinedScore));
                }
            }
        }

        // Sort results by combined score (best first)
        Collections.sort(results, Collections.reverseOrder());
        System.out.println("Number of results: " + results.size());
        return results;
    }

    /**
     * Applies plane-sweep algorithm to efficiently find spatial join candidates between two nodes.
     * This reduces the number of distance calculations from O(n*m) to O((n+m)*log(n+m)) where
     * n and m are the number of children in each node.
     */
    private List<SKJoinQuery.Result> planeSweepJoin(Node node1, Node node2, float spatialThreshold,
                                                    float textualThreshold, HashMap<Integer, Double> relevanceScores,
                                                    SKJoinQuery query) {
        List<SKJoinQuery.Result> candidates = new ArrayList<>();

        // Create sweep events for both nodes
        List<SweepEventHelper> events = new ArrayList<>();

        // Add events for node1 children (start events)
        int index1 = 0;
        for (Map.Entry<Integer, NodeEntry> entry : node1.getNodeEntries().entrySet()) {
            int childId = entry.getKey();
            IShape mbr = entry.getValue().getMBR();
            events.add(new SweepEventHelper(childId, mbr, true, index1, 1)); // node1 = source 1
            index1++;
        }

        // Add events for node2 children (start events)
        int index2 = 0;
        for (Map.Entry<Integer, NodeEntry> entry : node2.getNodeEntries().entrySet()) {
            int childId = entry.getKey();
            IShape mbr = entry.getValue().getMBR();
            events.add(new SweepEventHelper(childId, mbr, true, index2, 2)); // node2 = source 2
            index2++;
        }

        // Sort events by x-coordinate (sweep line moves left to right)
        events.sort((e1, e2) -> Double.compare(e1.mbr.getMBR().getMinX(), e2.mbr.getMBR().getMinX()));

        // Active set to track currently active MBRs from both nodes
        List<SweepEventHelper> activeNode1 = new ArrayList<>();
        List<SweepEventHelper> activeNode2 = new ArrayList<>();

        // Process events in sweep order
        for (SweepEventHelper event : events) {
            if (event.source == 1) {
                // Process node1 child against all active node2 children
                for (SweepEventHelper activeEvent : activeNode2) {
                    if (shouldProcessPair(event, activeEvent, spatialThreshold)) {
                        SKJoinQuery.Result candidate = createCandidate(event, activeEvent, node1, node2,
                                spatialThreshold, textualThreshold,
                                relevanceScores);
                        if (candidate != null) {
                            candidates.add(candidate);
                        }
                    }
                }
                activeNode1.add(event);
            } else {
                // Process node2 child against all active node1 children
                for (SweepEventHelper activeEvent : activeNode1) {
                    if (shouldProcessPair(activeEvent, event, spatialThreshold)) {
                        SKJoinQuery.Result candidate = createCandidate(activeEvent, event, node1, node2,
                                spatialThreshold, textualThreshold,
                                relevanceScores);
                        if (candidate != null) {
                            candidates.add(candidate);
                        }
                    }
                }
                activeNode2.add(event);
            }

            // Remove events that are too far behind the sweep line
            double currentX = event.mbr.getMBR().getMinX();
            activeNode1.removeIf(e -> currentX - e.mbr.getMBR().getMaxX() > spatialThreshold);
            activeNode2.removeIf(e -> currentX - e.mbr.getMBR().getMaxX() > spatialThreshold);
        }

        return candidates;
    }

    /**
     * Determines if a pair of sweep events should be processed based on spatial proximity.
     */
    private boolean shouldProcessPair(SweepEventHelper event1, SweepEventHelper event2, float spatialThreshold) {
        // Quick x-axis distance check
        double xDist = Math.abs(event1.mbr.getMBR().getCenterX() - event2.mbr.getMBR().getCenterX());
        if (xDist > spatialThreshold) {
            return false;
        }

        // Quick y-axis distance check
        double yDist = Math.abs(event1.mbr.getMBR().getCenterY() - event2.mbr.getMBR().getCenterY());
        if (yDist > spatialThreshold) {
            return false;
        }

        return true;
    }

    /**
     * Creates a candidate result from two sweep events if they satisfy all criteria.
     */
    private SKJoinQuery.Result createCandidate(SweepEventHelper event1, SweepEventHelper event2, Node node1, Node node2,
                                               float spatialThreshold, float textualThreshold,
                                               HashMap<Integer, Double> relevanceScores) {
        int childId1 = event1.childId;
        int childId2 = event2.childId;

        // Skip redundant pairs (when processing same node)
        if (node1 == node2 && childId1 >= childId2) {
            return null;
        }

        // Calculate exact spatial distance
        double spatialDistance = event1.mbr.getMinimumDistance(event2.mbr);

        // Skip if distance exceeds threshold
        if (spatialDistance > spatialThreshold) {
            return null;
        }

        // Calculate textual similarity
        double textualSimilarity = 1.0;
        if (textualThreshold > 0 && relevanceScores != null) {
            Double irScore = Math.min(relevanceScores.getOrDefault(childId1, 0.0),
                    relevanceScores.getOrDefault(childId2, 0.0));

            // Skip if either child has no textual relevance
            if (irScore <= 0) {
                return null;
            }

            textualSimilarity = irScore;

            // Skip if textual similarity doesn't meet threshold
            if (textualSimilarity < textualThreshold) {
                return null;
            }
        }

        return new SKJoinQuery.Result(childId1, childId2, spatialDistance, textualSimilarity, 0.0);
    }

    /**
     * Helper class for plane-sweep algorithm events.
     */
    private static class SweepEventHelper {
        final int childId;
        final IShape mbr;
        final boolean isStart;
        final int index;
        final int source; // 1 for node1, 2 for node2

        SweepEventHelper(int childId, IShape mbr, boolean isStart, int index, int source) {
            this.childId = childId;
            this.mbr = mbr;
            this.isStart = isStart;
            this.index = index;
            this.source = source;
        }
    }




    //==========================================================================================
    //=================================== Recursive JOIN =======================================
    //==========================================================================================

    boolean usePlaneSweep = false;

    /**
     * Performs a recursive self-join SK query using a depth-first traversal strategy.
     * This method explores the IR-tree recursively, processing pairs of nodes and applying
     * spatial and textual thresholds to filter results. The implementation adapts the
     * PPJ-IR algorithm from "Spatio-Textual Similarity Joins" by Bouros et al.
     *
     * <p>The recursive strategy:
     * <ul>
     *   <li>Traverses nodes in depth-first order to maximize memory efficiency</li>
     *   <li>Applies spatial and textual filtering at each level</li>
     *   <li>Uses inverted lists to quickly identify textually relevant pairs</li>
     * </ul>
     *
     * @param invertedFile The inverted file index used for textual relevance calculation
     * @param query The query object containing keywords and weights
     * @param spatialThreshold Maximum spatial distance between pairs
     * @param textualThreshold Minimum textual similarity between pairs
     * @return List of results containing pairs of object IDs and their combined similarity score
     */
    @Override
    public List<SKJoinQuery.Result> selfJoinSKQueryRecursive(IDocumentIndex invertedFile, SKJoinQuery query,
                                                             float spatialThreshold, float textualThreshold,
                                                             boolean adjustTextualThreshold, boolean usePlaneSweep) {
        List<SKJoinQuery.Result> results = new ArrayList<>();
        this.usePlaneSweep = usePlaneSweep;

        // Start recursive traversal from root
        NNEntryPair rootEntry = new NNEntryPair(
                new RtreeEntry(rootID, false),
                new RtreeEntry(rootID, false),
                0.0, 0.0, 0.0
        );

        float adjustedTextualThreshold = (adjustTextualThreshold) ? adjustTextualThreshold(textualThreshold, query.keywords.size()) : textualThreshold;
        selfJoinSKQueryRecursiveTraversal(rootEntry, invertedFile, query, spatialThreshold, adjustedTextualThreshold, results);

        // Sort results by combined score (best first)
        Collections.sort(results, Collections.reverseOrder());
        System.out.println("Number of results: " + results.size());
        return results;
    }

    /**
     * Recursive traversal method for self-join SK query.
     * This method processes pairs of nodes, applying spatial and textual thresholds,
     * and accumulating results in a depth-first manner.
     *
     * @param pairEntry The current pair of Rtree entries being processed
     * @param invertedFile The inverted file index used for textual relevance calculation
     * @param query The query object containing keywords and weights
     * @param spatialThreshold Maximum spatial distance between pairs
     * @param textualThreshold Minimum textual similarity between pairs
     * @param results List to accumulate results
     */
    private void selfJoinSKQueryRecursiveTraversal(NNEntryPair pairEntry, IDocumentIndex invertedFile,
                                                   SKJoinQuery query, float spatialThreshold, float textualThreshold,
                                                   List<SKJoinQuery.Result> results) {
        RtreeEntry rtentryX = pairEntry.entry1;
        RtreeEntry rtentryY = pairEntry.entry2;

        numOfVisitedNodes += 2;

        Node nodeX = readNode(rtentryX.getIdentifier());
        Node nodeY = readNode(rtentryY.getIdentifier());

        boolean isSelfJoin = (rtentryX.getIdentifier() == rtentryY.getIdentifier());

        // Base case: both nodes are leaf nodes
        if (nodeX.isLeaf() && nodeY.isLeaf()) {
            processLeafNodes(nodeX, nodeY, isSelfJoin, invertedFile, query, spatialThreshold, textualThreshold, results);
            return;
        }

        // Early spatial pruning for internal nodes
        if (nodeX.getMBR().getMinimumDistance(nodeY.getMBR()) > spatialThreshold) {
            return;
        }

        if (usePlaneSweep) {
            processInternalNodesWithPlainSweep(nodeX, nodeY, invertedFile, query,
                    spatialThreshold, textualThreshold, results);
        } else {
            // Process internal node pairs
            processInternalNodes(nodeX, nodeY, invertedFile, query, spatialThreshold, textualThreshold, results);
        }
    }

    /**
     * Processes pairs of leaf nodes and accumulates results based on spatial and textual thresholds.
     * This method handles the actual data objects (POIs) and applies the necessary filtering.
     *
     * @param nodeX The first leaf node being processed
     * @param nodeY The second leaf node being processed
     * @param isSelfJoin Indicates if this is a self-join operation
     * @param invertedFile The inverted file index used for textual relevance calculation
     * @param query The query object containing keywords and weights
     * @param spatialThreshold Maximum spatial distance between pairs
     * @param textualThreshold Minimum textual similarity between pairs
     * @param results List to accumulate results
     */
    private void processLeafNodes(Node nodeX, Node nodeY, boolean isSelfJoin,
                                  IDocumentIndex invertedFile, SKJoinQuery query,
                                  float spatialThreshold, float textualThreshold,
                                  List<SKJoinQuery.Result> results) {

        // Pre-calculate textual relevance scores once
        HashMap<Integer, Double> relevanceScores = null;
        if (textualThreshold > 0) {
            if (numberOfClusters > 0) {
                relevanceScores = invertedFile.calculateTextualRelevancyClusterEnhance(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.keywords, query.keywordWeights);
            } else {
                relevanceScores = invertedFile.calculateTextualRelevancy(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.keywords, query.keywordWeights);
            }

            if (relevanceScores == null || relevanceScores.isEmpty()) {
                return;
            }
        }

        // Convert node entries to lists for indexed access
        List<Map.Entry<Integer, NodeEntry>> entriesX = new ArrayList<>(nodeX.getNodeEntries().entrySet());
        List<Map.Entry<Integer, NodeEntry>> entriesY = new ArrayList<>(nodeY.getNodeEntries().entrySet());

        for (int idX = 0; idX < entriesX.size(); idX++) {
            int startY = isSelfJoin ? idX + 1 : 0; // Preserve self-join duplicate avoidance

            for (int idY = startY; idY < entriesY.size(); idY++) {
                // Get entries
                Map.Entry<Integer, NodeEntry> entryX = entriesX.get(idX);
                Map.Entry<Integer, NodeEntry> entryY = entriesY.get(idY);

                // Early spatial pruning
                double spatialDistance = entryX.getValue().getMBR().getMinimumDistance(entryY.getValue().getMBR());
                if (spatialDistance > spatialThreshold) {
                    continue;
                }

                // Get object identifiers
                int objectIdX = entryX.getKey();
                int objectIdY = entryY.getKey();

                // Calculate textual similarity
                double textualSimilarity = 1.0;
                if (textualThreshold > 0) {
                    textualSimilarity = Math.min(
                            relevanceScores.getOrDefault(objectIdX, 0.0),
                            relevanceScores.getOrDefault(objectIdY, 0.0));

                    if (textualSimilarity < textualThreshold) {
                        continue;
                    }
                }

                results.add(new SKJoinQuery.Result(objectIdX, objectIdY, spatialDistance, textualSimilarity,
                        combinedScore(spatialDistance, textualSimilarity)));
            }
        }
    }

    /**
     * Processes pairs of internal nodes and accumulates results based on spatial and textual thresholds.
     * This method handles the recursive traversal of internal nodes, applying the necessary filtering.
     *
     * @param nodeX The first internal node being processed
     * @param nodeY The second internal node being processed
     * @param invertedFile The inverted file index used for textual relevance calculation
     * @param query The query object containing keywords and weights
     * @param spatialThreshold Maximum spatial distance between pairs
     * @param textualThreshold Minimum textual similarity between pairs
     * @param results List to accumulate results
     */
    private void processInternalNodes(Node nodeX, Node nodeY,
                                      IDocumentIndex invertedFile, SKJoinQuery query,
                                      float spatialThreshold, float textualThreshold,
                                      List<SKJoinQuery.Result> results) {

        // Pre-calculate textual relevance scores once
        HashMap<Integer, Double> relevanceScores = null;
        if (textualThreshold > 0) {
            if (numberOfClusters > 0) {
                relevanceScores = invertedFile.calculateTextualRelevancyClusterEnhance(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.keywords, query.keywordWeights);
            } else {
                relevanceScores = invertedFile.calculateTextualRelevancy(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.keywords, query.keywordWeights);
            }

            if (relevanceScores == null || relevanceScores.isEmpty()) {
                return;
            }
        }

        // Iterate through all entries in nodeX
        for (Map.Entry<Integer, NodeEntry> entryX : nodeX.getNodeEntries().entrySet()) {
            int childIdX = entryX.getKey();
            NodeEntry nodeEntryX = entryX.getValue();
            Region mbrX = nodeEntryX.getMBR();

            // Iterate through all entries in nodeY
            for (Map.Entry<Integer, NodeEntry> entryY : nodeY.getNodeEntries().entrySet()) {
                int childIdY = entryY.getKey();
                NodeEntry nodeEntryY = entryY.getValue();
                Region mbrY = nodeEntryY.getMBR();

                // Early spatial pruning
                double spatialDistance = mbrX.getMinimumDistance(mbrY);
                if (spatialDistance > spatialThreshold) {
                    continue;
                }

                // Calculate textual upper bound
                double textualUpperBound = 1.0;
                if (textualThreshold > 0) {
                    textualUpperBound = Math.min(
                            relevanceScores.getOrDefault(childIdX, 0.0),
                            relevanceScores.getOrDefault(childIdY, 0.0));

                    if (textualUpperBound < textualThreshold) {
                        continue;
                    }
                }

                // Recursive call - process ALL internal node pairs
                boolean isLeafEntry = nodeX.getLevel() == 0;
                selfJoinSKQueryRecursiveTraversal(
                        new NNEntryPair(new RtreeEntry(childIdX, isLeafEntry),
                                new RtreeEntry(childIdY, isLeafEntry),
                                spatialDistance, textualUpperBound,
                                combinedScore(spatialDistance, textualUpperBound)),
                        invertedFile, query, spatialThreshold, textualThreshold, results);
            }
        }
    }


    private void processInternalNodesWithPlainSweep(Node nodeX, Node nodeY,
                                                    IDocumentIndex invertedFile, SKJoinQuery query,
                                                    float spatialThreshold, float textualThreshold,
                                                    List<SKJoinQuery.Result> results) {

        // Pre-calculate textual relevance scores once
        HashMap<Integer, Double> relevanceScores = null;
        if (textualThreshold > 0) {
            if (numberOfClusters > 0) {
                relevanceScores = invertedFile.calculateTextualRelevancyClusterEnhance(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.keywords, query.keywordWeights);
            } else {
                relevanceScores = invertedFile.calculateTextualRelevancy(
                        nodeX.getIdentifier(), nodeY.getIdentifier(), query.keywords, query.keywordWeights);
            }

            if (relevanceScores == null || relevanceScores.isEmpty()) {
                return;
            }
        }

        // Apply plane-sweep algorithm to find spatial candidates efficiently
        List<CandidatePair> candidates = planeSweepForRecursive(nodeX, nodeY, spatialThreshold,
                textualThreshold, relevanceScores);

        // Process each candidate pair recursively
        for (CandidatePair candidate : candidates) {
            boolean isLeafEntry = nodeX.getLevel() == 0;

            selfJoinSKQueryRecursiveTraversal(
                    new NNEntryPair(new RtreeEntry(candidate.childIdX, isLeafEntry),
                            new RtreeEntry(candidate.childIdY, isLeafEntry),
                            candidate.spatialDistance, candidate.textualUpperBound,
                            combinedScore(candidate.spatialDistance, candidate.textualUpperBound)),
                    invertedFile, query, spatialThreshold, textualThreshold, results);
        }
    }


    /**
     * Applies plane-sweep algorithm specifically for recursive traversal.
     */
    private List<CandidatePair> planeSweepForRecursive(Node nodeX, Node nodeY,
                                                       float spatialThreshold, float textualThreshold,
                                                       HashMap<Integer, Double> relevanceScores) {
        List<CandidatePair> candidates = new ArrayList<>();
        boolean isSelfJoin = (nodeX == nodeY);

        // Create sweep events for both nodes
        List<SweepEvent> events = new ArrayList<>();

        // Add events for nodeX children
        int indexX = 0;
        for (Map.Entry<Integer, NodeEntry> entry : nodeX.getNodeEntries().entrySet()) {
            int childId = entry.getKey();
            Region mbr = entry.getValue().getMBR();
            events.add(new SweepEvent(childId, mbr, indexX, 1)); // source 1 = nodeX
            indexX++;
        }

        // Add events for nodeY children (skip if self-join to avoid duplication)
        if (!isSelfJoin) {
            int indexY = 0;
            for (Map.Entry<Integer, NodeEntry> entry : nodeY.getNodeEntries().entrySet()) {
                int childId = entry.getKey();
                Region mbr = entry.getValue().getMBR();
                events.add(new SweepEvent(childId, mbr, indexY, 2)); // source 2 = nodeY
                indexY++;
            }
        }

        // Sort events by x-coordinate (left edge of MBR)
        events.sort(Comparator.comparingDouble(e -> e.mbr.getMBR().getMinX()));

        // Active sets for tracking currently active MBRs
        List<SweepEvent> activeNodeX = new ArrayList<>();
        List<SweepEvent> activeNodeY = new ArrayList<>();

        // Process events in sweep order
        for (SweepEvent event : events) {
            double currentX = event.mbr.getMBR().getMinX();

            if (event.source == 1) { // Event from nodeX
                // Test against all active events from nodeY
                for (SweepEvent activeEvent : activeNodeY) {
                    CandidatePair candidate = createCandidateIfValid(event, activeEvent, nodeX, nodeY,
                            spatialThreshold, textualThreshold, relevanceScores);
                    if (candidate != null) {
                        candidates.add(candidate);
                    }
                }

                // For self-join, also test against active events from nodeX
                if (isSelfJoin) {
                    for (SweepEvent activeEvent : activeNodeX) {
                        // Avoid duplicate pairs by ensuring consistent ordering
                        if (event.index > activeEvent.index) {
                            CandidatePair candidate = createCandidateIfValid(activeEvent, event, nodeX, nodeY,
                                    spatialThreshold, textualThreshold, relevanceScores);
                            if (candidate != null) {
                                candidates.add(candidate);
                            }
                        }
                    }
                }

                activeNodeX.add(event);
            } else { // Event from nodeY
                // Test against all active events from nodeX
                for (SweepEvent activeEvent : activeNodeX) {
                    CandidatePair candidate = createCandidateIfValid(activeEvent, event, nodeX, nodeY,
                            spatialThreshold, textualThreshold, relevanceScores);
                    if (candidate != null) {
                        candidates.add(candidate);
                    }
                }
                activeNodeY.add(event);
            }

            // Prune events that are too far behind the sweep line
            double pruneThreshold = currentX - spatialThreshold;
            activeNodeX.removeIf(e -> e.mbr.getMBR().getMaxX() < pruneThreshold);
            activeNodeY.removeIf(e -> e.mbr.getMBR().getMaxX() < pruneThreshold);
        }

        return candidates;
    }


    /**
     * Creates a candidate pair if it satisfies spatial and textual constraints.
     */
    private CandidatePair createCandidateIfValid(SweepEvent eventX, SweepEvent eventY,
                                                 Node nodeX, Node nodeY,
                                                 float spatialThreshold, float textualThreshold,
                                                 HashMap<Integer, Double> relevanceScores) {

        // Quick spatial pre-filter using bounding box overlap
        if (!spatiallyViable(eventX.mbr, eventY.mbr, spatialThreshold)) {
            return null;
        }

        // Calculate exact spatial distance
        double spatialDistance = eventX.mbr.getMinimumDistance(eventY.mbr);
        if (spatialDistance > spatialThreshold) {
            return null;
        }

        // Calculate textual upper bound
        double textualUpperBound = 1.0;
        if (textualThreshold > 0 && relevanceScores != null) {
            textualUpperBound = Math.min(
                    relevanceScores.getOrDefault(eventX.childId, 0.0),
                    relevanceScores.getOrDefault(eventY.childId, 0.0));

            if (textualUpperBound < textualThreshold) {
                return null;
            }
        }

        return new CandidatePair(eventX.childId, eventY.childId, spatialDistance, textualUpperBound);
    }

    /**
     * Quick spatial viability check using bounding box expansion.
     */
    private boolean spatiallyViable(IShape mbr1, IShape mbr2, float threshold) {
        Region r1 = mbr1.getMBR();
        Region r2 = mbr2.getMBR();

        // Check if expanded bounding boxes overlap
        return !(r1.getMinX() - threshold > r2.getMaxX() ||
                r2.getMinX() - threshold > r1.getMaxX() ||
                r1.getMinY() - threshold > r2.getMaxY() ||
                r2.getMinY() - threshold > r1.getMaxY());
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
     * Updated SweepEvent class for recursive approach.
     */
    private static class SweepEvent {
        final int childId;
        final IShape mbr;
        final int index;    // Original index in the node
        final int source;   // 1 for nodeX, 2 for nodeY

        SweepEvent(int childId, IShape mbr, int index, int source) {
            this.childId = childId;
            this.mbr = mbr;
            this.index = index;
            this.source = source;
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
                        ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.keywords, query.keywordWeights)
                        : invertedFile.rankingSum(node.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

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
                    double spatialDistance = nodeEntry.getMBR().getMinimumDistance(query.location);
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
                    ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.keywords, query.keywordWeights)
                    : invertedFile.rankingSum(node.getIdentifier(), query.keywords, query.keywordWeights);

            // Calculate costs for each child
            for (int childIdx = 0; childIdx < numChildren; childIdx++) {
                int childId = childIds.get(childIdx);
                IShape childMBR = childMBRs.get(childIdx);

                // Get textual relevance score (default 0 if no match)
                double irScore = similarities.getOrDefault(childId, 0.0);

                // Calculate spatial distance and combined score
                double spatialCost = childMBR.getMinimumDistance(query.location);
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
        // Normalize spatial cost using maximum dataset distance (clamped to [0,1])
        double spatialCost = Math.min(1.0, Math.max(0.0, spatial / datasetParameters.maxD));

        // Convert IR score to a cost (1 - relevance), ensuring it's in [0,1] range
        double keywordMismatchCost = Math.min(1.0, Math.max(0.0, 1.0 - ir));

        // Combine costs using alpha weighting parameter
        return alphaDistribution * spatialCost + (1.0 - alphaDistribution) * keywordMismatchCost;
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
            return Double.compare(n2.aggregateCost.getCombinedCost(), n1.aggregateCost.getCombinedCost());
        }
    }

}

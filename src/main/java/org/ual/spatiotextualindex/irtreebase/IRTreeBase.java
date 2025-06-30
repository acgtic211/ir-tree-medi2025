package org.ual.spatiotextualindex.irtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import org.ual.documentindex.HashMapInvertedFileIndex;
import org.ual.documentindex.IDocumentIndex;
import org.ual.documentindex.InvertedListEntry;
import org.ual.query.Query;
import org.ual.querytype.AggregateSKNNQuery;
import org.ual.querytype.SKJoinQuery;
import org.ual.querytype.SKNNQuery;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtree.RTree;
import org.ual.spatialindex.rtreebase.BaseNode;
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
public abstract class IRTreeBase extends RTree implements ISpatioTextualIndex {
    private static final Logger logger = LogManager.getLogger(IRTreeBase.class);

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
    public IRTreeBase(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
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
        // Processing queue for the tree traversal
        LinkedList<NNEntry> searchQueue = new LinkedList<>();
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

            BaseNode currentNode = readNode(rTreeEntry.getIdentifier());
            numOfVisitedNodes++;

            // Calculate cost for all queries against all children of current node
            HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, gnnkQuery.queries, currentNode);

            // Process each child node
            for (int childIndex = 0; childIndex < currentNode.getChildrenCount(); childIndex++) {
                List<Cost> queryCostsForChild = childCosts.get(childIndex);
                Cost aggregateCost = gnnkQuery.aggregator.getAggregateValue(queryCostsForChild, gnnkQuery.getWeights());
                int childId = currentNode.getChildIdentifier(childIndex);

                if (currentNode.getLevel() == 0) {  // Leaf node - data entry
                    // Add to candidate results and remove worst entry
                    candidateResults.add(new AggregateSKNNQuery.Result(childId, aggregateCost));
                    candidateResults.poll();
                    assert candidateResults.peek() != null;
                    pruningThreshold = candidateResults.peek().aggregateCost.getCombinedCost();
                } else {  // Non-leaf node - add to search queue for further processing
                    RtreeEntry childEntry = new RtreeEntry(childId, false);
                    NNEntry queueEntry = new NNEntry(childEntry, aggregateCost);
                    searchQueue.addFirst(queueEntry);  // Add to front for depth-first behavior
                }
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
            BaseNode currentNode = readNode(rTreeEntry.getIdentifier());
            numOfVisitedNodes++;

            // Calculate costs for all queries against all children of current node
            HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, sgnnkQuery.queries, currentNode);

            // Process each child node
            for (int childIndex = 0; childIndex < currentNode.getChildrenCount(); childIndex++) {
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
                int childId = currentNode.getChildIdentifier(childIndex);

                if (currentNode.getLevel() == 0) {  // Leaf node - data entry
                    // Add to candidate results and remove worst entry
                    candidateResults.add(new AggregateSKNNQuery.Result(childId, aggregateCost, selectedQueryIds));
                    candidateResults.poll();
                    assert candidateResults.peek() != null;
                    pruningThreshold = candidateResults.peek().aggregateCost.getCombinedCost();
                } else {  // Non-leaf node - add to search queue for further processing
                    searchQueue.addFirst(new NNEntry(new RtreeEntry(childId, false), selectedQueryIds, aggregateCost));
                }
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
                BaseNode node = readNode(rTreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Calculate costs for all queries against all children
                HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, gnnkQuery.queries, node);

                // Enqueue each child with its aggregate cost
                for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
                    // Get query costs for this child and calculate aggregate cost
                    List<Cost> queryCosts = childCosts.get(childIndex);
                    Cost aggregateCost = gnnkQuery.aggregator.getAggregateValue(queryCosts, gnnkQuery.getWeights());

                    // Determine if this child is a leaf entry
                    boolean isLeafEntry = node.getLevel() == 0;
                    int childId = node.getChildIdentifier(childIndex);

                    // Create entry and add to queue
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);
                    queue.add(new NNEntry(childEntry, allQueryIds, aggregateCost));
                }
            }
        }

        // Return results sorted by cost (best matches first)
        Collections.sort(results);
        return results;
    }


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
                BaseNode node = readNode(rTreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Get costs for all queries against all children
                HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, sgnnkQuery.queries, node);

                // Process each child
                for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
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
                    int childId = node.getChildIdentifier(childIndex);
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Add to queue for further processing
                    queue.add(new NNEntry(childEntry, selectedQueryIds, aggregateCost));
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
            BaseNode currentNode = readNode(rTreeEntry.getIdentifier());
            numOfVisitedNodes++;

            // Calculate costs for all queries against all children
            HashMap<Integer, List<Cost>> childCosts = calculateQueryCosts(invertedFile, sgnnkQuery.queries, currentNode);

            // Process each child of the current node
            for (int childIndex = 0; childIndex < currentNode.getChildrenCount(); childIndex++) {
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
                            int childId = currentNode.getChildIdentifier(childIndex);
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
                    int childId = currentNode.getChildIdentifier(childIndex);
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
                BaseNode node = readNode(currentRtreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Get keyword filter for all children of this node
                HashMap<Integer, Integer> keywordMatchCounts = invertedFile.booleanFilter(
                        node.getIdentifier(),
                        (ArrayList<Integer>) query.keywords
                );

                // Process each child of the current node
                for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
                    int childId = node.getChildIdentifier(childIndex);

                    // Check if child matches all keywords
                    Integer matchCount = keywordMatchCounts.get(childId);
                    if (matchCount == null || matchCount < query.keywords.size()) {
                        continue; // Skip nodes that don't contain all keywords
                    }

                    // Create appropriate entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate minimum distance to child node and add to queue
                    double minDistance = node.getChildMBR(childIndex).getMinimumDistance(query.location);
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
                BaseNode node = readNode(rtreeEntry.getIdentifier());
                numOfVisitedNodes++;

                // Get keyword filter for all children of this node
                HashMap<Integer, Integer> filter = invertedFile.booleanFilter(
                        node.getIdentifier(),
                        (ArrayList<Integer>) query.keywords
                );

                // Process each child of the current node
                for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
                    int childId = node.getChildIdentifier(childIndex);

                    // Check if child contains all keywords
                    Integer matchCount = filter.get(childId);
                    if (matchCount == null || matchCount < query.keywords.size()) {
                        continue; // Skip nodes that don't contain all keywords
                    }

                    // Create appropriate entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate minimum distance to child node and add to queue
                    double minDistance = node.getChildMBR(childIndex).getMinimumDistance(query.location);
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
                BaseNode node = readNode(rtreeEntry.getIdentifier());

                // Load inverted file for current node
                //invertedFile.load(node.getIdentifier());

                // Get keyword relevance scores for all children
                HashMap<Integer, Double> relevanceScores = (numberOfClusters != 0)
                    ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.keywords, query.keywordWeights)
                    : invertedFile.rankingSum(node.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                // Process each child node
                for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
                    int childId = node.getChildIdentifier(childIndex);

                    // Skip if no IR score available (no textual relevance)
                    Double irScore = relevanceScores.get(childId);
                    if (irScore == null) {
                        continue;
                    }

                    // Create entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate combined score using both spatial and textual measures
                    double spatialDistance = node.getChildMBR(childIndex).getMinimumDistance(query.location);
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

    // TODO: Temporary class for PairNNEntry, should be moved to a separate file
    class PairNNEntry implements Comparable<PairNNEntry> {
        public final RtreeEntry entry1;
        public final RtreeEntry entry2;
        public final double combinedCost;
        public final double spatialCost; // Debug: spatial cost for the pair
        public final double textualCost; // Debug: textual cost for the pair

        public PairNNEntry(RtreeEntry entry1, RtreeEntry entry2, double combinedCost) {
            this.entry1 = entry1;
            this.entry2 = entry2;
            this.combinedCost = combinedCost;
            this.spatialCost = 0.0;
            this.textualCost = 0.0;
        }

        public PairNNEntry(RtreeEntry entry1, RtreeEntry entry2, double spatialCost, double textualCost, double combinedCost) {
            this.entry1 = entry1;
            this.entry2 = entry2;
            this.spatialCost = spatialCost;
            this.textualCost = textualCost;
            this.combinedCost = combinedCost;
        }

        @Override
        public int compareTo(PairNNEntry other) {
            // First compare by combinedCost (primary sorting criteria)
            int result = Double.compare(this.combinedCost, other.combinedCost);
            if (result != 0) return result;

            // If combined costs are equal, compare by spatial cost
            result = Double.compare(this.spatialCost, other.spatialCost);
            if (result != 0) return result;

            // If spatial costs are also equal, compare by textual cost
            return Double.compare(this.textualCost, other.textualCost);
        }
    }

    // TODO: Temporary class for PairNNEntryComparator, should be moved to a separate file
    class PairNNEntryComparator implements Comparator<PairNNEntry> {
        @Override
        public int compare(PairNNEntry o1, PairNNEntry o2) {
            // First compare by combinedCost (primary sorting criteria)
            int result = Double.compare(o1.combinedCost, o2.combinedCost);
            if (result != 0) return result;

            // If combined costs are equal, compare by spatial cost
            result = Double.compare(o1.spatialCost, o2.spatialCost);
            if (result != 0) return result;

            // If spatial costs are also equal, compare by textual cost
            return Double.compare(o1.textualCost, o2.textualCost);
        }
    }

    // TODO: IMPORTANT: Change method call in QueryLogic, line 599, to swap methods

    /**
     * Performs a Spatial-Keyword Join Query to find pairs of objects that are spatially close
     * and textually similar.
     *
     * <p>This implementation uses a best-first traversal strategy where:
     * <ul>
     *   <li>Pairs of nodes are traversed in order of increasing combined cost</li>
     *   <li>Early pruning applies both spatial and textual thresholds</li>
     *   <li>Only pairs satisfying both thresholds are included in results</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param query Query object containing keywords and weights
     * @param spatialThreshold Maximum spatial distance between pairs
     * @param textualThreshold Minimum textual similarity between pairs
     * @return List of results containing pairs of object IDs and their combined similarity score
     */
    @Deprecated
    public List<SKJoinQuery.Result> selfJoinSKQueryTestIter1(IDocumentIndex invertedFile, SKJoinQuery query,
                                                             float spatialThreshold, float textualThreshold) {
        // Initialize priority queue for best-first traversal
        PriorityQueue<PairNNEntry> queue = new PriorityQueue<>(new PairNNEntryComparator());
        // Start search from root node
        queue.add(new PairNNEntry(new RtreeEntry(rootID, false), new RtreeEntry(rootID, false), 0.0, 0.0, 0.0));

        // Track results and threshold
        List<SKJoinQuery.Result> results = new ArrayList<>();
        double combinedThreshold = combinedScore(spatialThreshold, textualThreshold);
        logger.debug("Combined Threshold: {}", combinedThreshold);

        // Set for tracking processed pairs to avoid duplicates
        Set<String> processedPairs = new HashSet<>();

        while (!queue.isEmpty()) {
            PairNNEntry currentEntry = queue.poll();
            RtreeEntry rtreeEntry1 = currentEntry.entry1;
            RtreeEntry rtreeEntry2 = currentEntry.entry2;

            numOfVisitedNodes++;

            if (rtreeEntry1.isLeafEntry && rtreeEntry2.isLeafEntry) {
                // Both entries are data objects (POIs)
                // Early termination check - distance exceeds threshold or self-join
                int id1 = rtreeEntry1.getIdentifier();
                int id2 = rtreeEntry2.getIdentifier();

                // Testing combined, spatial, and textual costs, but is not necessary
                if (currentEntry.combinedCost > combinedThreshold ||
                    currentEntry.spatialCost > spatialThreshold ||
                    currentEntry.textualCost < textualThreshold ||
                    id1 == id2 ||
                    currentEntry.combinedCost == 0.0) {
                    continue;
                }

                // Create a unique key for this pair to avoid duplicates
                String pairKey = id1 < id2 ? id1 + ":" + id2 : id2 + ":" + id1;
                if (processedPairs.contains(pairKey)) {
                    continue;
                }
                processedPairs.add(pairKey);

                results.add(new SKJoinQuery.Result(id1, id2, currentEntry.spatialCost, currentEntry.textualCost, currentEntry.combinedCost));
            } else {
                // Process internal nodes
                BaseNode node1 = readNode(rtreeEntry1.getIdentifier());
                BaseNode node2 = readNode(rtreeEntry2.getIdentifier());
                // TODO: First approach using existing methods, should be improved later
                // Get keyword relevance scores for all children of node1 and node2
                HashMap<Integer, Double> relevanceScores1 = (numberOfClusters != 0)
                        ? invertedFile.rankingSumClusterEnhance(node1.getIdentifier(), query.keywords, query.keywordWeights)
                        : invertedFile.rankingSum(node1.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                HashMap<Integer, Double> relevanceScores2 = (numberOfClusters != 0)
                        ? invertedFile.rankingSumClusterEnhance(node2.getIdentifier(), query.keywords, query.keywordWeights)
                        : invertedFile.rankingSum(node2.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                // Generate all potential pairs between children of node1 and node2
                for (int i = 0; i < node1.getChildrenCount(); i++) {
                    int childId1 = node1.getChildIdentifier(i);
                    Double irScore1 = relevanceScores1.get(childId1);

                    // Skip if no textual relevance
                    if (irScore1 == null) continue;

                    for (int j = 0; j < node2.getChildrenCount(); j++) {
                        int childId2 = node2.getChildIdentifier(j);
                        Double irScore2 = relevanceScores2.get(childId2);

                        // Skip if no textual relevance
                        if (irScore2 == null) continue;

                        // Calculate minimum distance between MBRs
                        double spatialDistance = node1.getChildMBR(i).getMinimumDistance(node2.getChildMBR(j));

                        // Skip if distance exceeds threshold
                        if (spatialDistance > spatialThreshold) continue;
                        // TODO: This is a temporary solution, should be improved later
                        // Calculate textual similarity
                        double textualSimilarity = Math.min(irScore1, irScore2);

                        // Skip if textual similarity doesn't meet threshold
                        if (textualSimilarity < textualThreshold) continue;

                        // Calculate combined score
                        double combinedScore = combinedScore(spatialDistance, textualSimilarity);

                        // Create entries based on node level
                        boolean isLeafEntry1 = node1.getLevel() == 0;
                        boolean isLeafEntry2 = node2.getLevel() == 0;
                        RtreeEntry childEntry1 = new RtreeEntry(childId1, isLeafEntry1);
                        RtreeEntry childEntry2 = new RtreeEntry(childId2, isLeafEntry2);

                        // Add to queue for further processing
                        queue.add(new PairNNEntry(childEntry1, childEntry2, spatialDistance, textualSimilarity, combinedScore));
                    }
                }
            }
        }

        // Sort results by combined score (best first)
        Collections.sort(results, Collections.reverseOrder());
        return results;
    }



    /**
     * Performs a Spatial-Keyword Join Query to find pairs of objects that are spatially close
     * and textually similar, optimized for performance.
     *
     * <p>This implementation uses a best-first traversal strategy with early pruning techniques:
     * <ul>
     *   <li>Spatial filtering applied before expensive textual calculations</li>
     *   <li>Pruning of node pairs based on minimum distance between MBRs</li>
     *   <li>Efficient duplicate detection using numeric keys</li>
     *   <li>Textual relevance computed only when necessary</li>
     * </ul>
     *
     * @param invertedFile Document index used for textual relevance calculation
     * @param query Query object containing keywords and weights
     * @param spatialThreshold Maximum spatial distance between pairs
     * @param textualThreshold Minimum textual similarity between pairs
     * @return List of results containing pairs of object IDs and their combined similarity score
     */
    @Deprecated
    public List<SKJoinQuery.Result> selfJoinSKQueryTestIter2(IDocumentIndex invertedFile, SKJoinQuery query,
                                                             float spatialThreshold, float textualThreshold) {
        // TODO: This is a version with applied suggestions from the first version
        // Initialize priority queue for best-first traversal
        PriorityQueue<PairNNEntry> queue = new PriorityQueue<>(new PairNNEntryComparator());
        // Start search from root node
        queue.add(new PairNNEntry(new RtreeEntry(rootID, false), new RtreeEntry(rootID, false), 0.0, 0.0, 0.0));

        // Track results and threshold
        List<SKJoinQuery.Result> results = new ArrayList<>();
        double combinedThreshold = combinedScore(spatialThreshold, textualThreshold);
        logger.debug("Combined Threshold: {}", combinedThreshold);

        // Set for tracking processed pairs to avoid duplicates
        Set<String> processedPairs = new HashSet<>();

        while (!queue.isEmpty()) {
            PairNNEntry currentEntry = queue.poll();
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
                    currentEntry.textualCost < textualThreshold) {
                    continue;
                }

                // Create a unique key for this pair to avoid duplicates
                String pairKey = id1 < id2 ? id1 + ":" + id2 : id2 + ":" + id1;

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
                BaseNode node1 = readNode(rtreeEntry1.getIdentifier());
                BaseNode node2 = readNode(rtreeEntry2.getIdentifier());
                numOfVisitedNodes += 2;

                // Skip textual calculations if textual threshold is 0
                HashMap<Integer, Double> relevanceScores1 = null;
                HashMap<Integer, Double> relevanceScores2 = null;

                if (textualThreshold > 0) {
                    // Compute textual relevance only once per node
                    relevanceScores1 = (numberOfClusters != 0)
                            ? invertedFile.rankingSumClusterEnhance(node1.getIdentifier(), query.keywords, query.keywordWeights)
                            : invertedFile.rankingSum(node1.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                    relevanceScores2 = (numberOfClusters != 0)
                            ? invertedFile.rankingSumClusterEnhance(node2.getIdentifier(), query.keywords, query.keywordWeights)
                            : invertedFile.rankingSum(node2.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                    // Early exit if either node has no relevant keywords
                    if ((relevanceScores1 == null || relevanceScores1.isEmpty()) ||
                        (relevanceScores2 == null || relevanceScores2.isEmpty())) {
                        continue;
                    }
                }

                // Generate all potential pairs between children of node1 and node2
                for (int i = 0; i < node1.getChildrenCount(); i++) {
                    int childId1 = node1.getChildIdentifier(i);
                    IShape mbr1 = node1.getChildMBR(i);

                    for (int j = 0; j < node2.getChildrenCount(); j++) {
                        int childId2 = node2.getChildIdentifier(j);

                        // Skip redundant pairs (when at same level)
                        if (node1 == node2 && childId1 >= childId2) {
                            continue;
                        }

                        // Calculate spatial distance first (cheaper operation)
                        double spatialDistance = mbr1.getMinimumDistance(node2.getChildMBR(j));

                        // Skip if distance exceeds threshold
                        if (spatialDistance > spatialThreshold) {
                            continue;
                        }

                        // Skip textual calculations if threshold is 0
                        double textualSimilarity = 1.0;
                        if (textualThreshold > 0) {
                            Double irScore1 = relevanceScores1.get(childId1);
                            Double irScore2 = relevanceScores2.get(childId2);

                            // Skip if either child has no textual relevance
                            if (irScore1 == null || irScore2 == null) {
                                continue;
                            }

                            textualSimilarity = Math.min(irScore1, irScore2);

                            // Skip if textual similarity doesn't meet threshold
                            if (textualSimilarity < textualThreshold) {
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
                        queue.add(new PairNNEntry(childEntry1, childEntry2, spatialDistance,
                                                 textualSimilarity, combinedScore));
                    }
                }
            }
        }

        // Sort results by combined score (best first)
        Collections.sort(results, Collections.reverseOrder());
        return results;
    }



    // TODO: This is a version with applied suggestions from the second version
    public List<SKJoinQuery.Result> selfJoinSKQueryTestWithMergedInvLists(IDocumentIndex invertedFile, SKJoinQuery query,
                                                                         float spatialThreshold, float textualThreshold) {
        // Initialize priority queue for best-first traversal
        PriorityQueue<PairNNEntry> queue = new PriorityQueue<>(new PairNNEntryComparator());
        queue.add(new PairNNEntry(new RtreeEntry(rootID, false), new RtreeEntry(rootID, false), 0.0, 0.0, 0.0));

        // Track results and threshold
        List<SKJoinQuery.Result> results = new ArrayList<>();
        double combinedThreshold = combinedScore(spatialThreshold, textualThreshold);
        logger.debug("Combined Threshold: {}", combinedThreshold);

        // Set for tracking processed pairs to avoid duplicates
        Set<String> processedPairs = new HashSet<>();

        while (!queue.isEmpty()) {
            PairNNEntry currentEntry = queue.poll();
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
                    currentEntry.textualCost < textualThreshold) {
                    continue;
                }

                // Create a unique key for this pair to avoid duplicates
                String pairKey = id1 < id2 ? id1 + ":" + id2 : id2 + ":" + id1;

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
                BaseNode node1 = readNode(rtreeEntry1.getIdentifier());
                BaseNode node2 = readNode(rtreeEntry2.getIdentifier());
                numOfVisitedNodes += 2;

                HashMap<Integer, Double> relevanceScores = null;

                if (textualThreshold > 0) {
                    // Calculate textual similarity bounds for the pair of nodes
                    relevanceScores = invertedFile.calculateTextualRelevancy(
                        node1.getIdentifier(), node2.getIdentifier(), query.keywords, query.keywordWeights);

                    // Early exit if either node has no relevant keywords
                    if (relevanceScores == null || relevanceScores.isEmpty()) {
                        continue;
                    }
                }

                // Generate all potential pairs between children of node1 and node2
                for (int i = 0; i < node1.getChildrenCount(); i++) {
                    int childId1 = node1.getChildIdentifier(i);
                    IShape mbr1 = node1.getChildMBR(i);

                    for (int j = 0; j < node2.getChildrenCount(); j++) {
                        int childId2 = node2.getChildIdentifier(j);

                        // Skip redundant pairs (when at same level)
                        if (node1 == node2 && childId1 >= childId2) {
                            continue;
                        }

                        // Calculate spatial distance first (cheaper operation)
                        double spatialDistance = mbr1.getMinimumDistance(node2.getChildMBR(j));

                        // Skip if distance exceeds threshold
                        if (spatialDistance > spatialThreshold) {
                            continue;
                        }

                        // Calculate textual similarity
                        double textualSimilarity = 1.0;
                        if (textualThreshold > 0) {
                            Double irScore = Math.min(relevanceScores.getOrDefault(childId1, 0.0),
                                                    relevanceScores.getOrDefault(childId2, 0.0));

                            // Skip if either child has no textual relevance
                            if (irScore <= 0) {
                                continue;
                            }

                            textualSimilarity = irScore;

                            // Skip if textual similarity doesn't meet threshold
                            if (textualSimilarity < textualThreshold) {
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
                        queue.add(new PairNNEntry(childEntry1, childEntry2, spatialDistance,
                                                textualSimilarity, combinedScore));
                    }
                }
            }
        }

        // Sort results by combined score (best first)
        Collections.sort(results, Collections.reverseOrder());
        return results;
    }




    //==========================================================================================
    //================================ Testing Recursive Methods ===============================
    //==========================================================================================

    public List<SKJoinQuery.Result> selfJoinSKQuery(IDocumentIndex invertedFile, SKJoinQuery query, float spatialThreshold, float textualThreshold) {
        List<SKJoinQuery.Result> results = new ArrayList<>();
        // Start recursive traversal from root
        selfJoinSKQueryRecursiveTestIter1(rootID, rootID, invertedFile, query, spatialThreshold, textualThreshold, results);
        Collections.sort(results);
        return results;
    }

    // TODO: Testing, ignore for now
    // This is a self-join for spatio-textual queries where the same index is used for both sides of the join.
    // This is Bouros et al.'s approach for self-join queries in spatio-textual data. (Spatio-Textual Similarity Joins)
    // See selfJoinMinimumDistanceQuery
    // 1. For every pair of non-leaf nodes (Nx, Ny):
    //     - Fuse the invertedLists of of both nodes, for each pair of entries (Ex, Ey) en Nx x Ny to
    //       calculate the the upper bound of the textual overlap of any pair of obects (X, Y) indexed in each node.
    // 2. Use this upper bound with a lower bound that represents the spatial distance dist(Ex, Ey) to prune the (Ex, Ey) pairs
    //    if this margins are not inside the spatail and textual limits.
    private void selfJoinSKQueryRecursiveTestIter1(int nodeId1, int nodeId2, IDocumentIndex invertedFile,
                                          SKJoinQuery query, float spatialThreshold, float textualThreshold, List<SKJoinQuery.Result> results) {
        // Read the nodes
        BaseNode node1 = readNode(nodeId1);
        BaseNode node2 = readNode(nodeId2);

        // Check if we're comparing the same node to itself
        //boolean sameNode = (nodeId1 == nodeId2);

        // Start loop for first node's children
        for (int childIndex1 = 0; childIndex1 < node1.getChildrenCount(); ++childIndex1) {
            // Early filtering using the query region and max distance
            if (query.location.getMinimumDistance(node1.getDataMBR(childIndex1)) > spatialThreshold) {
                continue;
            }

            int childId1 = node1.getChildIdentifier(childIndex1);
            IShape childShape1 = node1.getChildShape(childIndex1);

            // Start loop for second node's children
            // If comparing same node, start from childIndex1+1 to avoid duplicate pairs
            //int startIdx = sameNode ? childIndex1 + 1 : 0;

//            // When comparing the same node, start from current index to avoid duplicate comparisons
//            int childIndex2Start = (nodeId1 == nodeId2) ? childIndex1 : 0;

            // Loop through second node's children
            for (int childIndex2 = 0; childIndex2 < node2.getChildrenCount(); ++childIndex2) {
//                // Skip if second child is too far from query region or first child
                if (query.location.getMinimumDistance(node2.getDataMBR(childIndex2)) > spatialThreshold ||
                        node1.getDataMBR(childIndex1).getMinimumDistance(node2.getDataMBR(childIndex2)) > spatialThreshold) {
                    continue;
                }

                int childId2 = node2.getChildIdentifier(childIndex2);
                IShape childShape2 = node2.getChildShape(childIndex2);


                //=================================================================================


                if (node1.isLeaf()) {
                    assert node2.isLeaf() : "Both nodes should be leaves in self-join.";
                    // Both are leaf nodes, these are actual objects to compare
                    // Skip self-comparison at leaf level
                    if (nodeId1 == nodeId2 && childIndex1 == childIndex2) {
                        continue;
                    }

                    // Process pairs only once (avoid duplicates and self-pairs)
                    if (childId1 < childId2) {
                        ArrayList<IData> pair = new ArrayList<>(2);
                        pair.add(new Data(node1.getNodeData(), node1.getDataMBR(childIndex1), childId1));
                        pair.add(new Data(node2.getNodeData(), node2.getDataMBR(childIndex2), childId2));
                        //pair.add(new Data(node1.getNodeData(), node1.getDataMBR(childIndex1), nodeId1));
                        //pair.add(new Data(node2.getNodeData(), node2.getDataMBR(childIndex2), nodeId2));

                        // Calculate spatial relevance between the pair
                        double spatialDistance = childShape1.getMinimumDistance(childShape2);
                        // Skip if spatial distance exceeds threshold
                        if (spatialDistance > spatialThreshold) {
                            continue; // Skip if too far apart
                        }
                        // TODO SKIP FOR NOW
                        // Calculate textual relevance between the pair
                        double textualRelevance = calculateTextualRelevance(invertedFile, pair, query);
                        // Skip if textual relevance is below threshold
                        if (textualRelevance < textualThreshold) {
                            continue; // Skip if below textual threshold
                        }
                        //double textualRelevance = 0.5f;
                        // If both spatial and textual relevance are within thresholds, add to results
                        results.add(new SKJoinQuery.Result(pair.get(0).getIdentifier(), pair.get(1).getIdentifier(),
                                spatialDistance, textualRelevance));
                    }
                } else { // Internal nodes - recursive descent
                    // Verify both nodes are at the same level
                    assert node1.getLevel() == node2.getLevel() : "Nodes in self-join should be at the same level.";

                    // TODO UPDATE
                    // Merge the inverted lists of both nodes, for each pair of entries (Ex, Ey) en Nx x Ny to
                    // calculate the upper bound of the textual overlap of any pair of objects (X, Y) indexed in each node.


                    // TODO TESTING
                    // Calculate textual relevance scores for both nodes
                    HashMap<Integer, Double> relevanceScores1 = invertedFile.rankingSum(node1.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);
                    HashMap<Integer, Double> relevanceScores2 = invertedFile.rankingSum(node2.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                    // Merge the relevance scores from both nodes
                    HashMap<Integer, Double> mergedScores = new HashMap<>(relevanceScores1);
                    relevanceScores2.forEach((childId, score) -> {
                        mergedScores.merge(childId, score, Math::max); // Use max score when IDs overlap
                    });

                    // Process each child node
                    for (int childIndex = 0; childIndex < node1.getChildrenCount(); childIndex++) {
                        int childId = node1.getChildIdentifier(childIndex);

                        // Skip if no IR score available (no textual relevance)
                        Double irScore = mergedScores.get(childId);
                        if (irScore == null) {
                            continue;
                        }

                        // Create entry based on node level
                        boolean isLeafEntry = node1.getLevel() == 0;
                        RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                        // TODO: Complete the self-join processing logic here
                        // This would include adding entries to the queue and continuing recursion
                        selfJoinSKQueryRecursiveTestIter1(childId1, childId2, invertedFile, query, spatialThreshold, textualThreshold, results);
                    }


                    // Continue recursion for nodes that are within max distance
//                    selfJoinSKQueryRecursiveTestIter1(
//                            node1.getChildIdentifier(childIndex1),
//                            node2.getChildIdentifier(childIndex2),
//                            invertedFile,
//                            query,
//                            spatialThreshold,
//                            textualThreshold,
//                            results
//                    );
                }


            }
        }
    }

    // TODO: Testing (ignore for now)
    // Helper method to calculate textual relevance between two objects
    private double calculateTextualRelevance(IDocumentIndex invertedFile, ArrayList<IData> pair, SKJoinQuery query) {

        // Assuming rankingSum returns a map of {keyword: score} for the given object and query keywords.
        int dataId1 = pair.get(0).getIdentifier();
        int dataId2 = pair.get(1).getIdentifier();
        HashMap<Integer, Double> scores1 = invertedFile.rankingSum(dataId1, query.keywords, query.keywordWeights);
        HashMap<Integer, Double> scores2 = invertedFile.rankingSum(dataId2, query.keywords, query.keywordWeights);

        double intersectionSum = 0.0;
        double unionSum = 0.0;

        for (Integer keyword : query.keywords) {
            Double score1 = scores1.getOrDefault(keyword, 0.0);
            Double score2 = scores2.getOrDefault(keyword, 0.0);
            intersectionSum += Math.min(score1, score2);
            unionSum += Math.max(score1, score2);
        }

        if (unionSum == 0.0) {
            return 0.0; // No shared relevance for any query keywords.
        }

        // The result is a normalized similarity score between 0 and 1.
        return intersectionSum / unionSum;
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
                BaseNode node = readNode(rtreeEntry.getIdentifier());

                // Load inverted file and get rankings
                //invertedFile.load(node.getIdentifier());
                HashMap<Integer, Double> relevanceScores = (numberOfClusters != 0)
                    ? invertedFile.rankingSumClusterEnhance(node.getIdentifier(), query.keywords, query.keywordWeights)
                    : invertedFile.rankingSum(node.getIdentifier(), (ArrayList<Integer>) query.keywords, query.keywordWeights);

                // Process each child node
                for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
                    int childId = node.getChildIdentifier(childIndex);

                    // Skip if no IR score available (no textual relevance)
                    Double irScore = relevanceScores.get(childId);
                    if (irScore == null) {
                        continue;
                    }

                    // Create entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(childId, isLeafEntry);

                    // Calculate combined score using both spatial and textual measures
                    double spatialDistance = node.getChildMBR(childIndex).getMinimumDistance(query.location);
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
    private HashMap<Integer, List<Cost>> calculateQueryCosts(IDocumentIndex invertedFile, List<Query> queries, BaseNode node) {
        int numChildren = node.getChildrenCount();
        if (numChildren == 0 || queries.isEmpty()) {
            return new HashMap<>(); // Early return for edge cases
        }

        // Result container: child index -> list of costs (one per query)
        HashMap<Integer, List<Cost>> costs = new HashMap<>(numChildren);

        // Pre-fetch all child data to avoid repeated method calls
        List<Integer> childIds = new ArrayList<>(numChildren);
        List<IShape> childMBRs = new ArrayList<>(numChildren);

        // Initialize data structures
        for (int i = 0; i < numChildren; i++) {
            childIds.add(node.getChildIdentifier(i));
            childMBRs.add(node.getChildMBR(i));
            costs.put(i, new ArrayList<>(queries.size()));
        }

        // Load inverted file once for this node
        //invertedFile.load(node.getIdentifier());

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

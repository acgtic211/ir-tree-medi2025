package org.ual.spatiotextualindex.irtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.documentindex.IDocumentIndex;
import org.ual.query.Query;
import org.ual.querytype.AggregateSKNNQuery;
import org.ual.querytype.Cost;
import org.ual.querytype.NNEntryExtended;
import org.ual.querytype.SKNNQuery;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtree.RTree;
import org.ual.spatialindex.rtreebase.BaseNode;
import org.ual.spatialindex.spatialindex.*;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;
import org.ual.utils.main.StatisticsLogic;

import java.util.*;

public abstract class IRTreeBase extends RTree implements ISpatioTextualIndex {
    private static final Logger logger = LogManager.getLogger(IRTreeBase.class);

    private static final int DEFAULT_NUMBER_CLUSTERS = 0;
    private static final double DEFAULT_BETA_AREA = 0.1;

    protected final int numberOfClusters;

    public IRTreeBase(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);
        //this.stats = new Statistics();

        this.numberOfClusters = this.getIntegerProperty(propertySet, "NumberOfClusters", i -> i >= 0,
                "Property NumberOfClusters must be >= 0");
    }


    @Override
    protected void registerSubclassDefaultValues() {
        super.registerSubclassDefaultValues(); // Good practice

        // Register defaults for properties specific to this SubClass
        defaultValues.put("NumberOfClusters", DEFAULT_NUMBER_CLUSTERS);
        defaultValues.put("BetaArea", DEFAULT_BETA_AREA);

        // Example: Subclass might intentionally override a base default, if allowed by design.
        // defaultValues.put("Tolerance", 0.05); // Overriding base default for "Tolerance"

        logger.debug("SubClass specific default values registered.");
    }

    // Example method to initialize properties in the subclass
//    public void initializeProperties(PropertySet propertySet) {
//        // Initialize base class properties (inherited)
//        this.numberOfClusters = this.getIntegerProperty(propertySet, "NumberOfClusters", i -> i > 0,
//                "Property NumberOfClusters must be > 0");
//
//        // Initialize subclass specific properties
//        this.subPrecision = this.getDoubleProperty(propertySet, "SubPrecision", p -> p > 0 && p < 1,
//                "SubPrecision must be between 0 and 1 (exclusive)");
//        this.processingMode = this.getEnumProperty(propertySet, "Mode", ProcessingMode.class, m -> m != null,
//                "ProcessingMode must be set");
//        this.maxIterations = this.getIntegerProperty(propertySet, "MaxIterations", i -> i >= 10,
//                "MaxIterations must be at least 10");
//
//        logger.info("SubClass properties initialized: NumClusters={}, SubPrecision={}, Mode={}, MaxIterations={}",
//                this.numberOfClusters, this.subPrecision, this.processingMode, this.maxIterations);
//
//        // Test getting an initial status (defined in BaseClass)
//        Status initialStatus = this.getEnumProperty(propertySet, "InitialStatus", Status.class, s -> true, "Status check");
//        logger.info("Retrieved InitialStatus: {}", initialStatus);
//    }





//    @Override
//    protected int getIntegerProperty(PropertySet propertySet, String key, Predicate<Integer> validator, String errorMessage) {
//        Object var = propertySet.getProperty(key);
//        if (var instanceof Integer) {
//            int value = (Integer) var;
//            if (validator.test(value)) {
//                return value;
//            }
//            throw new IllegalArgumentException(errorMessage);
//        }
//
//        logger.warn("Property '{}' not found or invalid. Using default value.", key);
//        return getDefaultIntegerValue(key);
//    }

//    private int getDefaultIntegerValue(String key) {
//        switch (key) {
//            case "NumberOfClusters": return DEFAULT_NUMBER_CLUSTERS;
//            default: throw new IllegalArgumentException("No default value defined for key: " + key);
//        }
//    }

//    @Override
//    protected double getDoubleProperty(PropertySet propertySet, String key, Predicate<Double> validator, String errorMessage) {
//        Object var = propertySet.getProperty(key);
//        if (var instanceof Double) {
//            double value = (Double) var;
//            if (validator.test(value)) {
//                return value;
//            }
//            throw new IllegalArgumentException(errorMessage);
//        }
//
//        logger.warn("Property '{}' not found or invalid. Using default value.", key);
//        return getDefaultDoubleValue(key);
//    }

//    private double getDefaultDoubleValue(String key) {
//        switch (key) {
//            case "BetaArea": return DEFAULT_BETA_AREA;
//            default: throw new IllegalArgumentException("No default value defined for key: " + key);
//        }
//    }


    //============================
    // Query methods
    //============================

    @Override
    public List<AggregateSKNNQuery.Result> gnnkBaseline(IDocumentIndex invertedFile, AggregateSKNNQuery gnnkQuery, int topk) {
        LinkedList<NNEntryExtended> list = new LinkedList<>();
        NNEntryExtended root = new NNEntryExtended(new RtreeEntry(rootID, false), new Cost(0, 0, 0));
        list.add(root);

        // Current (at most) k best objects, sorted according to their decreasing value of cost.
        // So the highest cost object will always be on top.
        PriorityQueue<AggregateSKNNQuery.Result> currentBestObjects =
                new PriorityQueue<>(topk, new WorstFirstNNEntryComparator());
        // Dummy objects
        for (int i = 0; i < topk; i++) {
            currentBestObjects.add(new AggregateSKNNQuery.Result(-1, new Cost(0, 0, Double.MAX_VALUE)));
        }

        // Cost of the highest valued node of current best objects
        double costBound = Double.MAX_VALUE;

        while (!list.isEmpty()) {
            NNEntryExtended first = list.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) first.entry;

            if (first.cost.totalCost > costBound)
                continue;

            BaseNode n = readNode(rTreeEntry.getIdentifier());
            numOfVisitedNodes++;

            HashMap<Integer, List<Cost>> costs = calculateQueryCosts(invertedFile, gnnkQuery.queries, n);

            // Individual query costs are calculated, now calculate aggregate query cost
            for (int child = 0; child < n.getChildrenCount(); child++) {
                List<Cost> queryCosts = costs.get(child);
                Cost aggregateCost = gnnkQuery.aggregator.getAggregateValue(queryCosts, gnnkQuery.getWeights());

                int childId = n.getChildIdentifier(child);
                if (n.getLevel() == 0) {
                    currentBestObjects.add(new AggregateSKNNQuery.Result(childId, aggregateCost));
                    currentBestObjects.poll();
                    assert currentBestObjects.peek() != null;
                    costBound = currentBestObjects.peek().aggregateCost.totalCost;
                } else {
                    rTreeEntry = new RtreeEntry(childId, false);
                    NNEntryExtended entry = new NNEntryExtended(rTreeEntry, aggregateCost);
                    list.addFirst(entry);
                }
            }
        }

        List<AggregateSKNNQuery.Result> results = new ArrayList<>(currentBestObjects);
        Collections.sort(results);

        return results;
    }

    /**
     * @return A list of objects with size at most k,
     * where objects are sorted according to the decreasing value of their costs.
     */
    @Override
    public List<AggregateSKNNQuery.Result> sgnnkBaseline(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk) {
        LinkedList<NNEntryExtended> list = new LinkedList<>();
        NNEntryExtended root = new NNEntryExtended(new RtreeEntry(rootID, false), new Cost(0, 0, 0));
        list.add(root);

        // Current (at most) k best objects, sorted according to their decreasing value of cost.
        // So the highest cost object will always be on top.
        PriorityQueue<AggregateSKNNQuery.Result> currentBestObjects =
                new PriorityQueue<>(topk, new WorstFirstNNEntryComparator());
        // Dummy objects
        for (int i = 0; i < topk; i++) {
            currentBestObjects.add(new AggregateSKNNQuery.Result(-1, new Cost(0, 0, Double.MAX_VALUE), null));
        }
        double costBound = Double.MAX_VALUE;

        while (list.size() != 0) {
            NNEntryExtended first = list.poll();
            if (first.cost.totalCost > costBound)
                continue;

            RtreeEntry rTreeEntry = (RtreeEntry) first.entry;
            BaseNode n = readNode(rTreeEntry.getIdentifier());

            numOfVisitedNodes++;

            HashMap<Integer, List<Cost>> costs = calculateQueryCosts(invertedFile, sgnnkQuery.queries, n);

            // Individual query costs are calculated, now calculate aggregate query cost
            for (int child = 0; child < n.getChildrenCount(); child++) {
                final List<Cost> queryCosts = costs.get(child);

                List<Integer> minimumCostQueryIndices = new ArrayList<>();
                for (int queryIndex = 0; queryIndex < queryCosts.size(); queryIndex++) {
                    minimumCostQueryIndices.add(queryIndex);
                }
                // Sort query indices according to increasing order of query cost
                minimumCostQueryIndices.sort(Comparator.comparingDouble(i -> queryCosts.get(i).totalCost));

//                minimumCostQueryIndices.sort((i1, i2) -> {
//                    if (queryCosts.get(i1).totalCost < queryCosts.get(i2).totalCost) return -1;
//                    else if (queryCosts.get(i1).totalCost > queryCosts.get(i2).totalCost) return 1;
//                    return 0;
//                });

                // Now choose first m queries with lowest cost
                List<Cost> minimumQueryCosts = new ArrayList<>();
                List<Integer> minimumCostQueryIds = new ArrayList<>();
                for (int i = 0; i < sgnnkQuery.subGroupSize; i++) {
                    int queryIndex = minimumCostQueryIndices.get(i);
                    minimumQueryCosts.add(queryCosts.get(queryIndex));
                    minimumCostQueryIds.add(sgnnkQuery.queries.get(queryIndex).id);
                }

                minimumQueryCosts = minimumQueryCosts.subList(0, sgnnkQuery.subGroupSize);
                minimumCostQueryIndices = minimumCostQueryIndices.subList(0, sgnnkQuery.subGroupSize);
                List<Double> minimumQueryWeights = new ArrayList<>();
                for (Integer queryIndex : minimumCostQueryIndices) {
                    minimumQueryWeights.add(sgnnkQuery.queries.get(queryIndex).weight);
                }

                Cost aggregateCost = sgnnkQuery.aggregator.getAggregateValue(minimumQueryCosts, minimumQueryWeights);
                int childId = n.getChildIdentifier(child);

                if (n.getLevel() == 0) {
                    currentBestObjects.add(new AggregateSKNNQuery.Result(childId, aggregateCost, minimumCostQueryIds));
                    currentBestObjects.poll();
                    assert currentBestObjects.peek() != null;
                    costBound = currentBestObjects.peek().aggregateCost.totalCost;
                } else {
                    rTreeEntry = new RtreeEntry(childId, false);
                    list.addFirst(new NNEntryExtended(rTreeEntry, minimumCostQueryIds, aggregateCost));
                }

            }
        }

        List<AggregateSKNNQuery.Result> results = new ArrayList<>(currentBestObjects);
        Collections.sort(results);

        return results;
    }


    /**
     * @return A list of objects with size at most k,
     * where objects are sorted according to the decreasing value of their costs.
     */
//    @Override
//    public List<AggregateSKNNQuery.Result> gnnk(IDocumentIndex invertedFile, AggregateSKNNQuery gnnkQuery, int topk) {
//        PriorityQueue<NNEntryExtended> queue = new PriorityQueue<>();
//        NNEntryExtended root = new NNEntryExtended(new RtreeEntry(rootID, false), new Cost(0, 0, 0));
//        queue.add(root);
//
//        List<AggregateSKNNQuery.Result> results = new ArrayList<>();
//
//        while (!queue.isEmpty() && results.size() < topk) {
//            NNEntryExtended first = queue.poll();
//            RtreeEntry rTreeEntry = (RtreeEntry) first.entry;
//
//            if (rTreeEntry.isLeafEntry) {
//                //results.add(new AggregateSKNNQuery.Result(first.entry.getIdentifier(), first.cost));
//                results.add(new AggregateSKNNQuery.Result(first.entry.getIdentifier(), first.cost, first.queryIndices)); // TODO FIX NOT RETURNING QUERY INDICES
//            } else {
//                BaseNode n = readNode(rTreeEntry.getIdentifier());
//
//                numOfVisitedNodes++;
//
//                HashMap<Integer, List<Cost>> costs = calculateQueryCosts(invertedFile, gnnkQuery.queries, n);
//                //logger.info("Query costs calculation: {}  ns", StatisticsLogic.getElapsedTimeNanos());
//
//                // Individual query costs are calculated, now calculate aggregate query cost
//                for (int child = 0; child < n.getChildrenCount(); child++) {
//                    List<Cost> queryCosts = costs.get(child);
//                    Cost aggregateCost = gnnkQuery.aggregator.getAggregateValue(queryCosts, gnnkQuery.getWeights());
//
//                    // Collect the indices for all queries
//                    List<Integer> queryIndices = new ArrayList<>();
//                    for (int i = 0; i < gnnkQuery.queries.size(); i++) {
//                        queryIndices.add(gnnkQuery.queries.get(i).id);
//                    }
//
//                    //log.debug("Node Type: {}, Level: {}", n.type, n.level);
//                    if (n.getLevel() == 0) {
//                        rTreeEntry = new RtreeEntry(n.getChildIdentifier(child), true);
//                    } else {
//                        rTreeEntry = new RtreeEntry(n.getChildIdentifier(child), false);
//                    }
//
//                    //queue.add(new NNEntryExtended(rTreeEntry, aggregateCost));
//                    queue.add(new NNEntryExtended(rTreeEntry, queryIndices, aggregateCost));
//                }
//            }
//        }
//
//
//        Collections.sort(results);
//        return results;
//    }


    @Override
    public List<AggregateSKNNQuery.Result> gnnk(IDocumentIndex invertedFile, AggregateSKNNQuery gnnkQuery, int topk) {
        PriorityQueue<NNEntryExtended> queue = new PriorityQueue<>();

        // Pre-calculate the list of all query IDs to avoid repeated creation.
        List<Integer> allQueryIds = null;
        if (gnnkQuery.queries != null && !gnnkQuery.queries.isEmpty()) {
            allQueryIds = new ArrayList<>(gnnkQuery.queries.size());
            for (Query query : gnnkQuery.queries) {
                allQueryIds.add(query.id);
            }
        }

        // The root RtreeEntry is marked as not a leaf, so it will enter the 'else' block.
        // Its children will receive the 'allQueryIds' list.
        NNEntryExtended root = new NNEntryExtended(new RtreeEntry(rootID, false), new Cost(0, 0, 0));
        queue.add(root);

        List<AggregateSKNNQuery.Result> results = new ArrayList<>();

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntryExtended first = queue.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) first.entry;

            if (rTreeEntry.isLeafEntry) {
                // 'first.queryIndices' will be the 'allQueryIds' list passed down from its parent.
                results.add(new AggregateSKNNQuery.Result(first.entry.getIdentifier(), first.cost, first.queryIndices));
            } else {
                BaseNode n = readNode(rTreeEntry.getIdentifier());
                numOfVisitedNodes++;
                HashMap<Integer, List<Cost>> costs = calculateQueryCosts(invertedFile, gnnkQuery.queries, n);

                for (int child = 0; child < n.getChildrenCount(); child++) {
                    List<Cost> queryCosts = costs.get(child);
                    Cost aggregateCost = gnnkQuery.aggregator.getAggregateValue(queryCosts, gnnkQuery.getWeights());

                    RtreeEntry childRtreeEntry;
                    if (n.getLevel() == 0) { // Children of this node are data entries (leaves)
                        childRtreeEntry = new RtreeEntry(n.getChildIdentifier(child), true);
                    } else { // Children are further index nodes
                        childRtreeEntry = new RtreeEntry(n.getChildIdentifier(child), false);
                    }

                    // Use the pre-calculated 'allQueryIds' list instance.
                    queue.add(new NNEntryExtended(childRtreeEntry, allQueryIds, aggregateCost));
                }
            }
        }

        Collections.sort(results);
        return results;
    }

    /**
     * @return A list of objects with size at most k,
     * where objects are sorted according to the decreasing value of their costs.
     */
    @Override
    public List<AggregateSKNNQuery.Result> sgnnk(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk) {
        PriorityQueue<NNEntryExtended> queue = new PriorityQueue<>();
        NNEntryExtended root = new NNEntryExtended(new RtreeEntry(rootID, false), new Cost(0, 0, 0));
        queue.add(root);

        List<AggregateSKNNQuery.Result> results = new ArrayList<>();

        while (queue.size() != 0 && results.size() < topk) {
            NNEntryExtended first = queue.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) first.entry;

            if (rTreeEntry.isLeafEntry) {
                results.add(new AggregateSKNNQuery.Result(first.entry.getIdentifier(), first.cost, first.queryIndices));
            } else {
                BaseNode n = readNode(rTreeEntry.getIdentifier());
                numOfVisitedNodes++;

//				if (!levelVsVisitedNodes.containsKey(n.level))
//					levelVsVisitedNodes.put(n.level, new ArrayList<AggregateQuery.Result>());
//				levelVsVisitedNodes.get(n.level).add(new AggregateQuery.Result(n.identifier, first.cost));

                HashMap<Integer, List<Cost>> costs = calculateQueryCosts(invertedFile, sgnnkQuery.queries, n);

                // Individual query costs are calculated, now calculate aggregate query cost
                for (int child = 0; child < n.getChildrenCount(); child++) {
                    final List<Cost> queryCosts = costs.get(child);

                    List<Integer> minimumCostQueryIndices = new ArrayList<>();
                    for (int queryIndex = 0; queryIndex < queryCosts.size(); queryIndex++) {
                        minimumCostQueryIndices.add(queryIndex);
                    }
                    // Sort query indices according to increasing order of query cost
                    minimumCostQueryIndices.sort(Comparator.comparingDouble(i -> queryCosts.get(i).totalCost));
//                    Collections.sort(minimumCostQueryIndices, (i1, i2) -> {
//                        if (queryCosts.get(i1).totalCost < queryCosts.get(i2).totalCost) return -1;
//                        else if (queryCosts.get(i1).totalCost > queryCosts.get(i2).totalCost) return 1;
//                        return 0;
//                    });

                    // Now choose first m queries with lowest cost
                    List<Cost> minimumQueryCosts = new ArrayList<>();
                    List<Integer> minimumCostQueryIds = new ArrayList<>();
                    for (int i = 0; i < sgnnkQuery.subGroupSize; i++) {
                        Integer queryIndex = minimumCostQueryIndices.get(i);
                        minimumQueryCosts.add(queryCosts.get(queryIndex));
                        minimumCostQueryIds.add(sgnnkQuery.queries.get(queryIndex).id);
                    }

                    minimumQueryCosts = minimumQueryCosts.subList(0, sgnnkQuery.subGroupSize);
                    minimumCostQueryIndices = minimumCostQueryIndices.subList(0, sgnnkQuery.subGroupSize);

                    List<Double> minimumQueryWeights = new ArrayList<>();
                    for (Integer queryIndex : minimumCostQueryIndices) {
                        minimumQueryWeights.add(sgnnkQuery.queries.get(queryIndex).weight);
                    }

                    Cost aggregateCost = sgnnkQuery.aggregator.getAggregateValue(minimumQueryCosts, minimumQueryWeights);

                    if (n.getLevel() == 0) {
                        rTreeEntry = new RtreeEntry(n.getChildIdentifier(child), true);
                    } else {
                        rTreeEntry = new RtreeEntry(n.getChildIdentifier(child), false);
                    }

                    NNEntryExtended entry = new NNEntryExtended(rTreeEntry, minimumCostQueryIds, aggregateCost);
//					System.out.println(entry);
                    queue.add(entry);
                }
            }
        }

        Collections.sort(results);
        return results;
    }

    /**
     * @return A list of objects with size at most k,
     * where objects are sorted according to the decreasing value of their costs.
     */
    @Override
    public Map<Integer, List<AggregateSKNNQuery.Result>> sgnnkExtended(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk) {
        PriorityQueue<NNEntryExtended> queue = new PriorityQueue<>();
        NNEntryExtended root = new NNEntryExtended(new RtreeEntry(rootID, false), new Cost(0, 0, 0), null);
        queue.add(root);

        Map<Integer, PriorityQueue<AggregateSKNNQuery.Result>> topResults = new HashMap<>();
        for (int i = sgnnkQuery.subGroupSize; i <= sgnnkQuery.groupSize; i++) {
            PriorityQueue<AggregateSKNNQuery.Result> bestResults = new PriorityQueue<>(topk, new WorstFirstNNEntryComparator());
            for (int j = 0; j < topk; j++) {
                bestResults.add(new AggregateSKNNQuery.Result(-1, new Cost(0, 0, Double.MAX_VALUE), null));
            }
            topResults.put(i, bestResults);
        }

        while (queue.size() != 0) {
            NNEntryExtended first = queue.poll();
            RtreeEntry rTreeEntry = (RtreeEntry) first.entry;

            // For root, querycosts will be null
            if (first.queryCosts != null) {
                boolean pruneNode = true;
                for (int i = 0; i < first.queryCosts.size(); i++) {
                    double prunningBound = topResults.get(i + sgnnkQuery.subGroupSize).peek().aggregateCost.totalCost;
//					System.out.println(prunningBound);
                    if (first.queryCosts.get(i).totalCost < prunningBound)
                        pruneNode = false;
                }
                if (pruneNode) continue;
            }

            BaseNode n = readNode(rTreeEntry.getIdentifier());

            numOfVisitedNodes++;

            HashMap<Integer, List<Cost>> costs = calculateQueryCosts(invertedFile, sgnnkQuery.queries, n);

            // Individual query costs are calculated, now calculate aggregate query cost
            for (int child = 0; child < n.getChildrenCount(); child++) {
                final List<Cost> queryCosts = costs.get(child);

                List<Integer> minimumCostQueryIndices = new ArrayList<>();
                for (int queryIndex = 0; queryIndex < queryCosts.size(); queryIndex++) {
                    minimumCostQueryIndices.add(queryIndex);
                }
                // Sort query indices according to increasing order of query cost
                minimumCostQueryIndices.sort(Comparator.comparingDouble(i -> queryCosts.get(i).totalCost));
//                Collections.sort(minimumCostQueryIndices, (i1, i2) -> {
//                    if (queryCosts.get(i1).totalCost < queryCosts.get(i2).totalCost) return -1;
//                    else if (queryCosts.get(i1).totalCost > queryCosts.get(i2).totalCost) return 1;
//                    return 0;
//                });

                // Now choose first m queries with lowest cost
                List<Cost> minimumQueryCosts = new ArrayList<>();
                List<Integer> minimumCostQueryIds = new ArrayList<>();
                for (int i = 0; i < sgnnkQuery.groupSize; i++) {
                    Integer queryIndex = minimumCostQueryIndices.get(i);
                    minimumQueryCosts.add(queryCosts.get(queryIndex));
                    minimumCostQueryIds.add(sgnnkQuery.queries.get(queryIndex).id);
                }

                sgnnkQuery.aggregator.initializeAccumulator();
                for (int i = 0; i < sgnnkQuery.subGroupSize - 1; i++) {
                    int queryIndex = minimumCostQueryIndices.get(i);
                    sgnnkQuery.aggregator.accumulate(minimumQueryCosts.get(i),
                            sgnnkQuery.queries.get(queryIndex).weight);
                }

                Cost minQueryCost = null;
                boolean prune = true;
                List<Cost> aggregateQueryCosts = new ArrayList<>();

                for (int i = sgnnkQuery.subGroupSize - 1; i < sgnnkQuery.groupSize; i++) {
                    int queryIndex = minimumCostQueryIndices.get(i);
                    sgnnkQuery.aggregator.accumulate(minimumQueryCosts.get(i),
                            sgnnkQuery.queries.get(queryIndex).weight);
                    Cost queryCost = sgnnkQuery.aggregator.getAccumulatedValue();
                    aggregateQueryCosts.add(queryCost);

                    PriorityQueue<AggregateSKNNQuery.Result> bestResults = topResults.get(i + 1);
                    List<Integer> queryIds = minimumCostQueryIds.subList(0, i + 1);
                    assert bestResults.peek() != null;
                    if (queryCost.totalCost < bestResults.peek().aggregateCost.totalCost) {
                        prune = false;
                        if (n.getLevel() == 0) {
                            bestResults.add(new AggregateSKNNQuery.Result(n.getChildIdentifier(child), queryCost, queryIds));
                            bestResults.poll();
                        }

                        if (minQueryCost == null || minQueryCost.totalCost < queryCost.totalCost) {
                            minQueryCost = queryCost;
                        }
                    }
                }

                if (n.getLevel() > 0 && !prune) {
                    rTreeEntry = new RtreeEntry(n.getChildIdentifier(child), false);
                    queue.add(new NNEntryExtended(rTreeEntry, minQueryCost, aggregateQueryCosts));
                }
            }
        }

        Map<Integer, List<AggregateSKNNQuery.Result>> results = new HashMap<>();
        for (Integer subgroupSize : topResults.keySet()) {
            List<AggregateSKNNQuery.Result> result = new ArrayList<>(topResults.get(subgroupSize));
            Collections.sort(result);
            results.put(subgroupSize, result);
        }
        return results;
    }


    @Override
    public List<SKNNQuery.Result> booleanRangeQuery(IDocumentIndex invertedFile, SKNNQuery query, float radius) {
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());
        RtreeEntry rtreeEntry = new RtreeEntry(rootID, false);
        queue.add(new NNEntry(rtreeEntry, 0.0));

        List<SKNNQuery.Result> results = new ArrayList<>();

        // TODO (DEBUG) REMOVE topk limit (10)
        while (!queue.isEmpty() /*&& results.size() < 10*/) {
            NNEntry first = queue.poll();
            rtreeEntry = (RtreeEntry) first.node;    //TODO CHANGE NODE FOR ENTRY


            if(rtreeEntry.isLeafEntry) {
                if(radius < first.minDistance)
                    break;
                results.add(new SKNNQuery.Result(first.node.getIdentifier(), first.minDistance));
            } else {
                BaseNode node = readNode(rtreeEntry.getIdentifier());

                numOfVisitedNodes++;
                HashMap<Integer, Integer> filter = invertedFile.booleanFilter(node.getIdentifier(), (ArrayList<Integer>) query.keywords);

                for (int child = 0; child < node.getChildrenCount(); child++) {
                    Integer var = filter.get(node.getChildIdentifier(child));

                    if(var == null) {
                        continue;
                    } else {
                        int hit = var;
                        if(hit < query.keywords.size())   //TODO Change to !=
                            continue;
                    }

                    if (node.getLevel() == 0) {
                        rtreeEntry = new RtreeEntry(node.getChildIdentifier(child), true);
                    } else {
                        rtreeEntry = new RtreeEntry(node.getChildIdentifier(child),false);
                    }

                    queue.add(new NNEntry(rtreeEntry, node.getChildMBR(child).getMinimumDistance(query.location)));
                }
            }
        }

        Collections.sort(results);
        logger.info("Number of BRQ results: Radius = {} - Number: {}", radius, results.size());
        return results;
    }


    @Override
    public List<SKNNQuery.Result> booleanKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
        //PriorityQueue<NNEntry> queue = new PriorityQueue(100, new NNEntryComparator());
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());


        RtreeEntry rtreeEntry = new RtreeEntry(rootID, false);
        queue.add(new NNEntry(rtreeEntry, 0.0));
//        int count = 0;

        List<SKNNQuery.Result> results = new ArrayList<>();

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry first = queue.poll();
            rtreeEntry = (RtreeEntry)first.node;

            if(rtreeEntry.isLeafEntry) {
//                count++;
                results.add(new SKNNQuery.Result(first.node.getIdentifier(), first.minDistance));

//                if(count >= topk)
//                    break;
            } else {
                BaseNode node = readNode(rtreeEntry.getIdentifier());
                HashMap<Integer, Integer> filter = invertedFile.booleanFilter(node.getIdentifier(), (ArrayList<Integer>) query.keywords);

                numOfVisitedNodes++;

                for (int child = 0; child < node.getChildrenCount(); child++) {
                    Integer var = filter.get(node.getChildIdentifier(child));
                    if(var == null)
                        continue;
                    else {
                        int hit = var;
                        if(hit < query.keywords.size()) //TODO Test between != and < (changed from <)
                            continue;
                    }

                    if (node.getLevel() == 0) {
                        rtreeEntry = new RtreeEntry(node.getChildIdentifier(child), true);
                    } else {
                        rtreeEntry = new RtreeEntry(node.getChildIdentifier(child),false);
                    }

                    queue.add(new NNEntry(rtreeEntry, node.getChildMBR(child).getMinimumDistance(query.location)));
                }
            }
        }

        Collections.sort(results);
        return results;
    }

    // TODO FIX the minDIstance discrepancy
    @Override
    public List<SKNNQuery.Result> topkKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk) {
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(new NNEntryComparatorMinDistance());
        RtreeEntry rtreeEntry = new RtreeEntry(rootID, false);
        queue.add(new NNEntry(rtreeEntry, 0.0));

        int count = 0;
        double knearest = Double.MAX_VALUE;

        List<SKNNQuery.Result> results = new ArrayList<>();

        while (!queue.isEmpty() && results.size() < topk) {
            NNEntry first = queue.poll();
            rtreeEntry = (RtreeEntry) first.node;

            numOfVisitedNodes++;

            if (rtreeEntry.isLeafEntry) {
                if (count >= topk || first.minDistance > knearest) //TODO CHANGED AND FOR OR
                    break;

                count++;
                results.add(new SKNNQuery.Result(rtreeEntry.getIdentifier(), first.cost, first.minDistance));
                knearest = first.minDistance;
            } else {
                BaseNode node = readNode(rtreeEntry.getIdentifier());
                HashMap<Integer, Double> filter;

                invertedFile.load(node.getIdentifier()); //Important!!!

                if (numberOfClusters != 0)
                    filter = invertedFile.rankingSumClusterEnhance(query.keywords, query.keywordWeights);
                else
                    filter = invertedFile.rankingSum((ArrayList<Integer>) query.keywords, query.keywordWeights); // TODO ADDED keywordWeights

                for (int child = 0; child < node.getChildrenCount(); child++) {
                    double irscore;
                    Double var = filter.get(node.getChildIdentifier(child));
                    if (var == null)
                        continue;
                    else
                        irscore = var;

                    if (node.getLevel() == 0) {
                        rtreeEntry = new RtreeEntry(node.getChildIdentifier(child), true);
                    } else {
                        rtreeEntry = new RtreeEntry(node.getChildIdentifier(child), false);
                    }
                    double mind = combinedScore(node.getChildMBR(child).getMinimumDistance(query.location), irscore);

                    queue.add(new NNEntry(rtreeEntry, mind));

                }
            }
        }
        Collections.sort(results);
        return results;
    }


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
     * @param invertedFile The inverted file index that stores keyword information for each node.
     *                    Used to compute textual relevance scores during traversal.
     * @param q           The query object containing both the spatial location (point) and
     *                    keywords with optional weights for relevance calculation.
     * @param topk        The number of nearest neighbors to return. The algorithm will return
     *                    at most this many results, ordered by combined spatial-textual score.
     * @see Query
     * @see IDocumentIndex
     * @see #combinedScore(double, double)
     */
    public void lkt(IDocumentIndex invertedFile, Query q, int topk) {
        // Use diamond operator and more descriptive variable name
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(100, new NNEntryComparator());
        RtreeEntry entry = new RtreeEntry(rootID, false);
        queue.add(new NNEntry(entry, 0.0));

        int resultsFound = 0;
        double kthDistance = 0.0;

        while (!queue.isEmpty()) {
            NNEntry first = queue.poll();
            entry = (RtreeEntry) first.node;

            numOfVisitedNodes++;

            if (entry.isLeafEntry) {
                // Early termination condition
                if (resultsFound >= topk && first.minDistance > kthDistance) {
                    break;
                }

                resultsFound++;
                logger.debug("Leaf: {} , minDist: {}", entry.getIdentifier(), first.minDistance);
                kthDistance = first.minDistance;
            } else {
                BaseNode node = readNode(entry.getIdentifier());

                // Load inverted file and get rankings
                invertedFile.load(node.getIdentifier());
                HashMap<Integer, Double> filter = (numberOfClusters != 0)
                        ? invertedFile.rankingSumClusterEnhance(q.keywords, q.keywordWeights)
                        : invertedFile.rankingSum((ArrayList<Integer>) q.keywords, q.keywordWeights); // TODO ADDED keywordWeights

                // Process child nodes
                for (int child = 0; child < node.getChildrenCount(); child++) {
                    // Skip if no IR score available
                    Double irScore = filter.get(node.getChildIdentifier(child));
                    if (irScore == null) {
                        continue;
                    }

                    // Create entry based on node level
                    boolean isLeafEntry = node.getLevel() == 0;
                    RtreeEntry childEntry = new RtreeEntry(node.getChildIdentifier(child), isLeafEntry);

                    // Calculate combined score and add to queue
                    double combinedDistance = combinedScore(
                            node.getChildMBR(child).getMinimumDistance(q.location),
                            irScore);

                    queue.add(new NNEntry(childEntry, combinedDistance));
                }
            }
        }
    }


    /**
      * Calculates the spatial and textual costs for each query against all child nodes.
      * For each child node, computes a list of costs corresponding to each input query.
      *
      * @param invertedFile The inverted file index used to calculate textual relevance scores
      * @param queries List of queries, each containing location and keyword criteria
      * @param n The current node whose children are being evaluated
      * @return A HashMap where:
      *         - Key: Child node index (0-based)
      *         - Value: List of Cost objects, one per query, containing:
      *           - IR score (textual relevance)
      *           - Spatial distance
      *           - Combined cost (spatial + textual)
      */
//    private HashMap<Integer, List<Cost>> calculateQueryCosts(IDocumentIndex invertedFile, List<Query> queries, BaseNode n) {
//
//        HashMap<Integer, List<Cost>> costs = new HashMap<>();
//        HashMap<Integer, Double> similarities;
//
//        for (int child = 0; child < n.getChildrenCount(); child++) {
//            costs.put(child, new ArrayList<Cost>());
//        }
//
//        invertedFile.load(n.getIdentifier());
//        for (Query q : queries) {
//            if (numberOfClusters != 0) {
//                similarities = invertedFile.rankingSumClusterEnhance(q.keywords, q.keywordWeights);
//            }
//            else {
//                similarities = invertedFile.rankingSum(q.keywords, q.keywordWeights);
//            }
//
//            for (int child = 0; child < n.getChildrenCount(); child++) {
//                int childId = n.getChildIdentifier(child);
//                double irScore = 0;
//                if (similarities.containsKey(childId))
//                    irScore = similarities.get(childId);
//
//                double spatialCost = n.getChildMBR(child).getMinimumDistance(q.location);
//                double queryCost = combinedScore(spatialCost, irScore);
//
//                costs.get(child).add(new Cost(irScore, spatialCost, queryCost));
//            }
//        }
//        return costs;
//    }

    private HashMap<Integer, List<Cost>> calculateQueryCosts(IDocumentIndex invertedFile, List<Query> queries, BaseNode n) {
        HashMap<Integer, List<Cost>> costs = new HashMap<>(); // Stores final result: childIndex -> List<Cost>

        int numChildren = n.getChildrenCount();
        if (numChildren == 0) {
            return costs; // No children, no costs to calculate
        }

        List<Integer> childIdentifiers = new ArrayList<>(numChildren);
        List<IShape> childMBRs = new ArrayList<>(numChildren);

        // Pre-fetch all child identifiers and MBRs ONCE for node 'n'.
        // Also initialize the 'costs' map structure.
        for (int i = 0; i < numChildren; i++) {
            childIdentifiers.add(n.getChildIdentifier(i));
            childMBRs.add(n.getChildMBR(i));
            costs.put(i, new ArrayList<>(queries.size())); // Initialize list for each child index
        }

        invertedFile.load(n.getIdentifier()); // Load data for the current node 'n' once

        // Loop 1: Iterate over queries
        for (Query q : queries) {
            // Calculate IR similarities for the current query 'q' against all children of 'n'.
            // This map is keyed by actual child ID.
            HashMap<Integer, Double> similaritiesForQuery;
            if (numberOfClusters != 0) {
                similaritiesForQuery = invertedFile.rankingSumClusterEnhance(q.keywords, q.keywordWeights);
            } else {
                similaritiesForQuery = invertedFile.rankingSum(q.keywords, q.keywordWeights);
            }

            // Loop 2: Iterate over children (using pre-fetched data)
            for (int childIdx = 0; childIdx < numChildren; childIdx++) {
                int actualChildId = childIdentifiers.get(childIdx); // Use pre-fetched actual ID
                IShape childMBR = childMBRs.get(childIdx);          // Use pre-fetched MBR

                // Get IR score for the specific childId for the current query.
                // Default to 0.0 if not present.
                double irScore = similaritiesForQuery.getOrDefault(actualChildId, 0.0);

                // Calculate spatial cost using the pre-fetched MBR.
                double spatialCost = childMBR.getMinimumDistance(q.location);
                // Calculate combined cost.
                double queryCost = combinedScore(spatialCost, irScore);

                // Add the cost to the list for the current child (keyed by childIdx).
                costs.get(childIdx).add(new Cost(irScore, spatialCost, queryCost));
            }
        }
        return costs;
    }

    /**
     * Calculates a combined score that balances spatial proximity and keyword relevance.
     * The score is normalized between 0 and 1, where smaller values indicate better matches.
     *
     * @param spatial The spatial distance between query location and indexed object,
     *               measured in the dataset's distance units
     * @param ir      The information retrieval relevance score between 0 and 1,
     *               where 1 indicates perfect keyword match
     * @return A combined score between 0 and 1, computed as:
     *         alphaDistribution * (spatial/maxD) + (1-alphaDistribution) * (1-ir)
     */
    public double combinedScore(double spatial, double ir) {
        // Normalize spatial cost by maximum distance in dataset
        double spatialCost = Math.max(0, spatial / datasetParameters.maxD);

        // Convert IR score to a cost (1 - relevance)
        double keywordMismatchCost = Math.max(0, 1 - ir);

        // Combine costs using alpha weighting parameter
        return alphaDistribution * spatialCost + (1 - alphaDistribution) * keywordMismatchCost;
    }


    /**
     * Returns a string representation of the IRTreeBase with important parameters and statistics.
     * Extends the base RTree toString with IRTreeBase specific parameters.
     *
     * @return A formatted string containing node count, configuration parameters and statistics
     */
//    @Override
//    public String toString() {
//        StringBuilder sb = new StringBuilder();
//        sb.append("IRTreeBase{")
//          .append("\n  id=").append(rootID)
//          .append("\n  numOfVisitedNodes=").append(numOfVisitedNodes)
//          .append("\n  numberOfClusters=").append(numberOfClusters)
//          .append("\n  alphaDistribution=").append(alphaDistribution)
//          .append("\n  dimension=").append(dimension)
//          .append("\n  treeVariant=").append(treeVariant)
//          .append("\n  fillFactor=").append(fillFactor)
//          .append("\n  indexCapacity=").append(indexCapacity)
//          .append("\n  leafCapacity=").append(leafCapacity)
//          .append("\n  nearMinimumOverlapFactor=").append(nearMinimumOverlapFactor)
//          .append("\n  splitDistributionFactor=").append(splitDistributionFactor)
//          .append("\n  reinsertFactor=").append(reinsertFactor);
//
//        if (datasetParameters != null) {
//          sb.append("\n  datasetParameters=").append(datasetParameters);
//        }
//
//        sb.append("\n}");
//        return sb.toString();
//    }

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


    /**
     * Put the entry with highest cost first
     */
    private static class WorstFirstNNEntryComparator implements Comparator<AggregateSKNNQuery.Result> {

        @Override
        public int compare(AggregateSKNNQuery.Result n1, AggregateSKNNQuery.Result n2) {
            if (n1.aggregateCost.totalCost > n2.aggregateCost.totalCost)
                return -1;
            if (n1.aggregateCost.totalCost < n2.aggregateCost.totalCost)
                return 1;
            return 0;
        }

    }

    public int getVisitedNodes() {
        return numOfVisitedNodes;
    }

}

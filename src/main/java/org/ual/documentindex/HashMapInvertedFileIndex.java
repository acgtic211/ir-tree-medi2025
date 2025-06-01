package org.ual.documentindex;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.storage.WeightEntry;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class HashMapInvertedFileIndex implements IDocumentIndex {
    //ConcurrentHashMap: Replaces HashMap for nodeInvListStorage to improve thread safety and performance.
    //HashMap: Replaces ArrayList for invertedList to improve performance for sorted operations and binary search.
    //computeIfAbsent: Simplifies the logic for adding entries to the invertedList.

    protected ConcurrentHashMap<Integer, HashMap<Integer, InvertedListEntry>> nodeInvListStorage; // Inverted lists stored by node ID
    protected HashMap<Integer, InvertedListEntry> invertedList; // Inverted list content
    protected int numberOfClusters = 0;

    private static final Logger logger = LogManager.getLogger(HashMapInvertedFileIndex.class);

//    public HashMapInvertedFileIndex() {
//        nodeInvListStorage = new ConcurrentHashMap<>();
//    }

    public HashMapInvertedFileIndex(int numberOfClusters) {
        nodeInvListStorage = new ConcurrentHashMap<>();
        this.numberOfClusters = numberOfClusters;
    }

    public void create(int nodeId) {
        invertedList = new HashMap<>();
        nodeInvListStorage.put(nodeId, invertedList);
    }

    public void load(int nodeId) {
        invertedList = nodeInvListStorage.get(nodeId);
    }

    public void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document) {
        load(nodeId);
        //System.out.println("Adding document: " + docId + " to node: " + nodeId + " with " + document.size() + " entries" + " - " + document);
        for (WeightEntry docEntry : document) {
            InvertedListEntry invListEntry = invertedList.computeIfAbsent(docEntry.word, k -> new InvertedListEntry(docEntry.word));
            PlEntry plEntry = new PlEntry(docId, docEntry.weight);
            invListEntry.add(plEntry);
        }
    }


    public void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document, int cluster) {
        load(nodeId);

        for (WeightEntry docEntry : document) {
            InvertedListEntry invListEntry = invertedList.computeIfAbsent(docEntry.word, k -> new InvertedListEntry(docEntry.word));
            PlEntry plEntry = new PlEntry(docId, docEntry.weight, cluster);
            invListEntry.add(plEntry);
        }
    }


    public ArrayList<WeightEntry> store(int nodeId) {
        ArrayList<WeightEntry> pseudoDoc = new ArrayList<>();
        load(nodeId);

        for (InvertedListEntry invListEntry : invertedList.values()) {
            double maxWeight = invListEntry.pl.stream().mapToDouble(plEntry -> plEntry.weight).max().orElse(Double.NEGATIVE_INFINITY);
            WeightEntry weightEntry = new WeightEntry(invListEntry.term, maxWeight);
            pseudoDoc.add(weightEntry);
        }

        nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));
        invertedList.clear();

        return pseudoDoc;
    }


    // TODO MAKE THIS THE DEFUALT METHOD
    public ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId, int numOfClusters) {
        load(nodeId);

        // Pre-allocate with initialized ArrayLists to avoid nulls and set() calls
        ArrayList<ArrayList<WeightEntry>> pseudoDoc = new ArrayList<>(numberOfClusters);
        for (int i = 0; i < numberOfClusters; i++) {
            pseudoDoc.add(new ArrayList<>());
        }

        // Process each term's inverted list
        for (InvertedListEntry invListEntry : invertedList.values()) {
            // Only allocate the array when needed
            double[] maxWeight = new double[numberOfClusters];
            Arrays.fill(maxWeight, Double.NEGATIVE_INFINITY);

//            // Find max weights per cluster in a single pass
//            for (PlEntry plEntry : invListEntry.pl) {
//                int cluster = plEntry.cluster;
//                if (plEntry.weight > maxWeight[cluster]) {
//                    maxWeight[cluster] = plEntry.weight;
//                }
//            }

            // Find max weights per cluster in a single pass
            for (PlEntry plEntry : invListEntry.pl) {
                int cluster = plEntry.cluster;
                if (cluster >= 0 && cluster < numberOfClusters) { // Bounds check
                    if (plEntry.weight > maxWeight[cluster]) {
                        maxWeight[cluster] = plEntry.weight;
                    }
                } else {
                    logger.warn("Invalid cluster index {} for documentId {} and term {} during storeClusterEnhance.", plEntry.cluster, plEntry.documentId, invListEntry.term);
                }
            }

            // Add non-empty entries to pseudoDoc
            int term = invListEntry.term;
            for (int j = 0; j < numberOfClusters; j++) {
                if (maxWeight[j] > Double.NEGATIVE_INFINITY) {
                    pseudoDoc.get(j).add(new WeightEntry(term, maxWeight[j]));
                }
            }
        }

        // Store and clear the inverted list
        nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));
        invertedList.clear();

        return pseudoDoc;
    }


    // TODO OLD ACCESING STATIC VARIABLES DELETE
//    @Deprecated
//    public ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId) {
//        load(nodeId);
//
//        // Pre-allocate with initialized ArrayLists to avoid nulls and set() calls
//        ArrayList<ArrayList<WeightEntry>> pseudoDoc = new ArrayList<>(RTree.numOfClusters);
//        for (int i = 0; i < RTree.numOfClusters; i++) {
//            pseudoDoc.add(new ArrayList<>());
//        }
//
//        // Process each term's inverted list
//        for (InvertedListEntry invListEntry : invertedList.values()) {
//            // Only allocate the array when needed
//            double[] maxWeight = new double[RTree.numOfClusters];
//            Arrays.fill(maxWeight, Double.NEGATIVE_INFINITY);
//
//            // Find max weights per cluster in a single pass
//            for (PlEntry plEntry : invListEntry.pl) {
//                int cluster = plEntry.cluster;
//                if (plEntry.weight > maxWeight[cluster]) {
//                    maxWeight[cluster] = plEntry.weight;
//                }
//            }
//
//            // Add non-empty entries to pseudoDoc
//            int term = invListEntry.term;
//            for (int j = 0; j < RTree.numOfClusters; j++) {
//                if (maxWeight[j] > Double.NEGATIVE_INFINITY) {
//                    pseudoDoc.get(j).add(new WeightEntry(term, maxWeight[j]));
//                }
//            }
//        }
//
//        // Store and clear the inverted list
//        nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));
//        invertedList.clear();
//
//        return pseudoDoc;
//    }

        // TODO ORIGINAL
//    public ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId) {
//        ArrayList<ArrayList<WeightEntry>> pseudoDoc = new ArrayList<>(Collections.nCopies(RTree.numOfClusters, null));
//
//        for (int i = 0; i < RTree.numOfClusters; i++) {
//            pseudoDoc.set(i, new ArrayList<>());
//        }
//
//        load(nodeId);
//
//        for (InvertedListEntry invListEntry : invertedList.values()) {
//            double[] maxWeight = new double[RTree.numOfClusters];
//            Arrays.fill(maxWeight, Double.NEGATIVE_INFINITY);
//
//            for (PlEntry plEntry : invListEntry.pl) {
//                maxWeight[plEntry.cluster] = Math.max(maxWeight[plEntry.cluster], plEntry.weight);
//                logger.debug("Term: {} - DocID: {} - Cluster: {} - Weight: {}", invListEntry.term, plEntry.documentId, plEntry.cluster, plEntry.weight);
//            }
//
//            for (int j = 0; j < maxWeight.length; j++) {
//                if (maxWeight[j] != Double.NEGATIVE_INFINITY) {
//                    WeightEntry weightEntry = new WeightEntry(invListEntry.term, maxWeight[j]);
//                    pseudoDoc.get(j).add(weightEntry);
//                }
//            }
//        }
//
//        nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));
//        invertedList.clear();
//
//        return pseudoDoc;
//    }

    // TODO ORIGINAL DELETE
//    @Override
//    @Deprecated
//    public ArrayList<ArrayList<WeightEntry>> storeClusterEnhanceDIRTree(int nodeId) {
//        //ArrayList<ArrayList<WeightEntry>> pseudoDoc = new ArrayList<>(Collections.nCopies(RTreeEnhanced.numOfClusters, new ArrayList<>()));
//
//        // Create separate ArrayList instances for each cluster
//        ArrayList<ArrayList<WeightEntry>> pseudoDoc = new ArrayList<>(RTreeEnhanced.numOfClusters);
//        for (int i = 0; i < RTreeEnhanced.numOfClusters; i++) {
//            pseudoDoc.add(new ArrayList<>());
//        }
//
//        load(nodeId);
//        logger.debug("DIR-tree nodeId: {}", nodeId);
//
//        for (InvertedListEntry invListEntry : invertedList.values()) {
//            double[] maxWeight = new double[RTreeEnhanced.numOfClusters];
//            Arrays.fill(maxWeight, Double.NEGATIVE_INFINITY);
//
//            for (PlEntry plEntry : invListEntry.pl) {
//                maxWeight[plEntry.cluster] = Math.max(maxWeight[plEntry.cluster], plEntry.weight);
//                logger.debug("ClusterDIR Term: {} - DocID: {} - Cluster: {} - Weight: {}", invListEntry.term, plEntry.documentId, plEntry.cluster, plEntry.weight);
//            }
//
//            for (int j = 0; j < maxWeight.length; j++) {
//                if (maxWeight[j] != Double.NEGATIVE_INFINITY) {
//                    pseudoDoc.get(j).add(new WeightEntry(invListEntry.term, maxWeight[j]));
//                }
//            }
//        }
//
//        nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));
//        invertedList.clear();
//
//        return pseudoDoc;
//    }


//    public ArrayList<ArrayList<WeightEntry>> storeClusterEnhanceDIRTree(int nodeId) {
//        // Corrected initialization
//        ArrayList<ArrayList<WeightEntry>> pseudoDoc = new ArrayList<>(RTreeEnhanced.numOfClusters);
//        for (int i = 0; i < RTreeEnhanced.numOfClusters; i++) {
//            pseudoDoc.add(new ArrayList<>());
//        }
//
//        load(nodeId);
//        logger.debug("DIR-tree nodeId: {}", nodeId);
//
//        for (InvertedListEntry invListEntry : invertedList.values()) {
//            double[] maxWeight = new double[RTreeEnhanced.numOfClusters];
//            Arrays.fill(maxWeight, Double.NEGATIVE_INFINITY);
//
//            for (PlEntry plEntry : invListEntry.pl) {
//                // Ensure plEntry.cluster is within bounds [0, RTreeEnhanced.numOfClusters - 1]
//                if (plEntry.cluster >= 0 && plEntry.cluster < RTreeEnhanced.numOfClusters) {
//                    maxWeight[plEntry.cluster] = Math.max(maxWeight[plEntry.cluster], plEntry.weight);
//                    logger.debug("ClusterDIR Term: {} - DocID: {} - Cluster: {} - Weight: {}", invListEntry.term, plEntry.documentId, plEntry.cluster, plEntry.weight);
//                } else {
//                    // Log or handle invalid cluster index
//                    logger.warn("Invalid cluster index {} for documentId {} and term {}", plEntry.cluster, plEntry.documentId, invListEntry.term);
//                }
//            }
//
//            for (int j = 0; j < maxWeight.length; j++) {
//                if (maxWeight[j] != Double.NEGATIVE_INFINITY) {
//                    // Ensure pseudoDoc.get(j) is valid before adding
//                    if (j < pseudoDoc.size()) {
//                        pseudoDoc.get(j).add(new WeightEntry(invListEntry.term, maxWeight[j]));
//                    }
//                }
//            }
//        }
//
//        nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));
//        invertedList.clear();
//
//        return pseudoDoc;
//    }

    /**
     * Read the posting list of this keyword i.e. the documents which contains this keyword
     */
    @Override
    public ArrayList<PlEntry> read(int keyword) {
        InvertedListEntry invListEntry = invertedList.get(keyword);

        if (invListEntry != null) {
            return new ArrayList<>(invListEntry.pl);
        } else {
            return null;
        }
    }

//    @Override
//    public HashMap<Integer, Double> rankingSum(ArrayList<Integer> keywords) {
//        HashMap<Integer, Double> filter = new HashMap<>();
//
//        for (Integer keyword : keywords) {
//            ArrayList<PlEntry> docList = read(keyword);
//            if (docList == null) {
//                continue;
//            }
//            for (PlEntry ple : docList) {
//                filter.merge(ple.documentId, ple.weight, Double::sum);
//            }
//        }
//
//        return filter;
//    }

    /**
     * Optimized rankingSum that avoids copying posting lists.
     */
    @Override
    @Deprecated
    public HashMap<Integer, Double> rankingSum(ArrayList<Integer> keywords) {
        HashMap<Integer, Double> filter = new HashMap<>();
        if (this.invertedList == null) {
            return filter;
        }

        for (Integer keyword : keywords) {
            InvertedListEntry invListEntry = this.invertedList.get(keyword);
            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                continue;
            }
            for (PlEntry ple : invListEntry.pl) { // Iterate directly
                filter.merge(ple.documentId, ple.weight, Double::sum);
            }
        }
        return filter;
    }

//    @Override
//    public HashMap<Integer, Double> rankingSum(List<Integer> keywords, List<Double> keywordWeights) {
//        HashMap<Integer, Double> filter = new HashMap<>();
//        for (int i = 0; i < keywords.size(); i++) {
//            int keyword = keywords.get(i);
//            double weight = keywordWeights.get(i);
//            ArrayList<PlEntry> docList = read(keyword);
//            if (docList == null) {
//                continue;
//            }
//            for (PlEntry ple : docList) {
//                filter.merge(ple.documentId, weight, Double::sum);
//            }
//        }
//        return filter;
//    }

    @Override
    public HashMap<Integer, Double> rankingSum(List<Integer> keywords, List<Double> keywordWeights) {
        HashMap<Integer, Double> filter = new HashMap<>();
        if (this.invertedList == null) {
            return filter;
        }

        for (int i = 0; i < keywords.size(); i++) {
            int keyword = keywords.get(i);
            double weight = keywordWeights.get(i); // This is the query keyword's weight

            InvertedListEntry invListEntry = this.invertedList.get(keyword);
            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                continue;
            }

            for (PlEntry ple : invListEntry.pl) { // Iterate directly
                filter.merge(ple.documentId, weight, Double::sum);
            }
        }
        return filter;
    }

    // TODO ORIGINAL
//    @Override
//    public HashMap<Integer, Double> rankingSumClusterEnhance(List<Integer> keywords, List<Double> keywordWeights) {
//        HashMap<String, Double> filter = new HashMap<>();
//        HashMap<Integer, Double> filterFinal = new HashMap<>();
//
//        for (int j = 0; j < keywords.size(); j++) {
//            int word = keywords.get(j);
//            double weight = keywordWeights.get(j);
//
//            ArrayList<PlEntry> doclist = read(word);
//            if (doclist == null) {
//                continue;
//            }
//
//            for (PlEntry ple : doclist) {
//                String key = ple.documentId + "," + ple.cluster;
//                filter.merge(key, weight, Double::sum);
//            }
//        }
//
//        for (Map.Entry<String, Double> entry : filter.entrySet()) {
//            String[] temp = entry.getKey().split(",");
//            int id = Integer.parseInt(temp[0]);
//            double value = entry.getValue();
//
//            filterFinal.merge(id, value, Math::max);
//        }
//
//        return filterFinal;
//    }

    // TODO FIRST IMPROVEMENT
//    @Override
//    public HashMap<Integer, Double> rankingSumClusterEnhance(List<Integer> keywords, List<Double> keywordWeights) {
//        HashMap<Integer, HashMap<Integer, Double>> filter = new HashMap<>();
//        HashMap<Integer, Double> filterFinal = new HashMap<>();
//
//        for (int j = 0; j < keywords.size(); j++) {
//            int word = keywords.get(j);
//            double weight = keywordWeights.get(j);
//
//            ArrayList<PlEntry> doclist = read(word);
//            if (doclist == null) {
//                continue;
//            }
//
//            for (PlEntry ple : doclist) {
//                filter
//                    .computeIfAbsent(ple.documentId, k -> new HashMap<>())
//                    .merge(ple.cluster, weight, Double::sum);
//            }
//        }
//
//        for (Map.Entry<Integer, HashMap<Integer, Double>> entry : filter.entrySet()) {
//            int docId = entry.getKey();
//            double maxScore = entry.getValue().values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
//            filterFinal.put(docId, maxScore);
//        }
//
//        return filterFinal;
//    }


    // TODO THIS IS INCORRECT
//    @Override
//    public HashMap<Integer, Double> rankingSumClusterEnhance(List<Integer> keywords, List<Double> keywordWeights) {
//        // Use primitive arrays for performance
//        double[][] clusterWeights = new double[keywords.size()][numberOfClusters];
//        for (double[] row : clusterWeights) {
//            Arrays.fill(row, Double.NEGATIVE_INFINITY);
//        }
//
//        // Iterate over keywords and calculate weights
//        for (int i = 0; i < keywords.size(); i++) {
//            int keyword = keywords.get(i);
//            double weight = keywordWeights.get(i);
//
//            ArrayList<PlEntry> docList = read(keyword);
//            if (docList == null) {
//                continue;
//            }
//
//            for (PlEntry ple : docList) {
//                int cluster = ple.cluster;
//                clusterWeights[i][cluster] = Math.max(clusterWeights[i][cluster], weight);
//            }
//        }
//
//        // Aggregate maximum weights for each document
//        HashMap<Integer, Double> filterFinal = new HashMap<>();
//        for (int i = 0; i < clusterWeights.length; i++) {
//            for (int cluster = 0; cluster < numberOfClusters; cluster++) {
//                if (clusterWeights[i][cluster] > Double.NEGATIVE_INFINITY) {
//                    filterFinal.merge(i, clusterWeights[i][cluster], Math::max);
//                }
//            }
//        }
//
//        return filterFinal;
//    }

//    @Override
//    public HashMap<Integer, Double> rankingSumClusterEnhance(List<Integer> keywords, List<Double> keywordWeights) {
//        HashMap<Integer, HashMap<Integer, Double>> filterIntermediate = new HashMap<>();
//        HashMap<Integer, Double> filterFinal = new HashMap<>();
//
//        for (int j = 0; j < keywords.size(); j++) {
//            int word = keywords.get(j);
//            double weight = keywordWeights.get(j);
//
//            ArrayList<PlEntry> doclist = read(word);
//            if (doclist == null) {
//                continue;
//            }
//
//            for (PlEntry ple : doclist) {
//                filterIntermediate
//                    .computeIfAbsent(ple.documentId, k -> new HashMap<>())
//                    .merge(ple.cluster, weight, Double::sum);
//            }
//        }
//
//        for (Map.Entry<Integer, HashMap<Integer, Double>> entry : filterIntermediate.entrySet()) {
//            int docId = entry.getKey();
//            double maxScore = 0.0;
//            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
//                maxScore = entry.getValue().values().stream()
//                            .mapToDouble(Double::doubleValue)
//                            .max()
//                            .orElse(0.0);
//            }
//            if (maxScore > 0) { // Only add documents with a positive score
//                filterFinal.put(docId, maxScore);
//            }
//        }
//
//        return filterFinal;
//    }

//    @Override
//    public HashMap<Integer, Double> rankingSumClusterEnhance(List<Integer> keywords, List<Double> keywordWeights) {
//        HashMap<Integer, HashMap<Integer, Double>> filterIntermediate = new HashMap<>();
//        HashMap<Integer, Double> filterFinal = new HashMap<>();
//
//        // If this.invertedList is null, it means the data for the current node context
//        // was not loaded (e.g., node ID not found in nodeInvListStorage).
//        // In this case, no results can be generated.
//        if (this.invertedList == null) {
//            // Optionally log a warning: logger.warn("Inverted list is null for rankingSumClusterEnhance. Node data might not have been loaded.");
//            return filterFinal; // Return an empty map
//        }
//
//        for (int j = 0; j < keywords.size(); j++) {
//            int word = keywords.get(j);
//            double weight = keywordWeights.get(j);
//
//            // Directly access the InvertedListEntry from the loaded invertedList for the current node.
//            InvertedListEntry invListEntry = this.invertedList.get(word);
//
//            // Proceed only if the keyword exists and has a non-empty posting list.
//            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
//                continue;
//            }
//
//            // Iterate directly over the PlEntry list within InvertedListEntry, avoiding a copy.
//            for (PlEntry ple : invListEntry.pl) {
//                filterIntermediate
//                    .computeIfAbsent(ple.documentId, k -> new HashMap<>())
//                    .merge(ple.cluster, weight, Double::sum);
//            }
//        }
//
//        for (Map.Entry<Integer, HashMap<Integer, Double>> entry : filterIntermediate.entrySet()) {
//            int docId = entry.getKey();
//            HashMap<Integer, Double> clusterScores = entry.getValue(); // Guaranteed non-null by computeIfAbsent
//            double maxScore = 0.0;
//
//            if (clusterScores != null && !clusterScores.isEmpty()) { // Check if map is not empty
//                maxScore = clusterScores.values().stream()
//                            .mapToDouble(Double::doubleValue)
//                            .max()
//                            .orElse(0.0); // Handles empty stream case, though guarded by !isEmpty()
//            }
//
//            if (maxScore > 0) { // Only add documents with a positive score
//                filterFinal.put(docId, maxScore);
//            }
//        }
//
//        return filterFinal;
//    }

    // TODO RESTORE FROM HERE
    @Override
    public HashMap<Integer, Double> rankingSumClusterEnhance(List<Integer> keywords, List<Double> keywordWeights) {
        HashMap<Integer, Double> filterFinal = new HashMap<>();
        if (this.invertedList == null) {
            return filterFinal;
        }

        // Use array-based approach if numberOfClusters is positive and reasonably small
        if (this.numberOfClusters > 0) {
            // Stores docId -> array_of_scores_per_cluster
            HashMap<Integer, double[]> docClusterScores = new HashMap<>();

            for (int j = 0; j < keywords.size(); j++) {
                int word = keywords.get(j);
                double keywordQueryWeight = keywordWeights.get(j);

                InvertedListEntry invListEntry = this.invertedList.get(word);
                if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                    continue;
                }

                for (PlEntry ple : invListEntry.pl) {
                    if (ple.cluster < 0 || ple.cluster >= this.numberOfClusters) {
                        logger.warn("Invalid cluster ID {} for document {}, term {}. Skipping entry.", ple.cluster, ple.documentId, word);
                        continue;
                    }
                    double[] scoresForDoc = docClusterScores.computeIfAbsent(ple.documentId, k -> new double[this.numberOfClusters]);
                    scoresForDoc[ple.cluster] += keywordQueryWeight;
                }
            }

            for (Map.Entry<Integer, double[]> entry : docClusterScores.entrySet()) {
                int docId = entry.getKey();
                double[] scores = entry.getValue();
                double maxScore = 0.0;
                for (double score : scores) {
                    if (score > maxScore) {
                        maxScore = score;
                    }
                }
                if (maxScore > 0) {
                    filterFinal.put(docId, maxScore);
                }
            }
        } else { // Fallback to original logic if numberOfClusters is not set (or handle as error)
            logger.warn("rankingSumClusterEnhance called with numberOfClusters <= 0. Using non-optimal map-based approach.");
            // This is the previous map-based logic, kept as a fallback.
            HashMap<Integer, HashMap<Integer, Double>> filterIntermediate = new HashMap<>();
            for (int j = 0; j < keywords.size(); j++) {
                int word = keywords.get(j);
                double weight = keywordWeights.get(j);
                InvertedListEntry invListEntry = this.invertedList.get(word);
                if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                    continue;
                }
                for (PlEntry ple : invListEntry.pl) {
                    filterIntermediate
                            .computeIfAbsent(ple.documentId, k -> new HashMap<>())
                            .merge(ple.cluster, weight, Double::sum);
                }
            }
            for (Map.Entry<Integer, HashMap<Integer, Double>> entry : filterIntermediate.entrySet()) {
                int docId = entry.getKey();
                HashMap<Integer, Double> clusterScores = entry.getValue();
                double maxScore = 0.0;
                if (clusterScores != null && !clusterScores.isEmpty()) {
                    maxScore = clusterScores.values().stream()
                            .mapToDouble(Double::doubleValue)
                            .max()
                            .orElse(0.0);
                }
                if (maxScore > 0) {
                    filterFinal.put(docId, maxScore);
                }
            }
        }
        return filterFinal;
    }



//    @Override
//    public HashMap<Integer, Integer> booleanFilter(int treeId, ArrayList<Integer> keywords) {
//        HashMap<Integer, Integer> filter = new HashMap<>();
//
//        load(treeId);
//
//        for (int word : keywords) {
//            ArrayList<PlEntry> doclist = read(word);
//            if (doclist == null) {
//                continue;
//            }
//
//            for (PlEntry ple : doclist) {
//                filter.merge(ple.documentId, 1, Integer::sum);
//            }
//        }
//        return filter;
//    }

    @Override
    public HashMap<Integer, Integer> booleanFilter(int treeId, ArrayList<Integer> keywords) {
        HashMap<Integer, Integer> filter = new HashMap<>();

        load(treeId); // Loads data into this.invertedList
        if (this.invertedList == null) { // Check if load was successful
            logger.warn("Inverted list for treeId {} not found in booleanFilter.", treeId);
            return filter;
        }


        for (int word : keywords) {
            InvertedListEntry invListEntry = this.invertedList.get(word); // Use loaded list
            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                continue;
            }

            for (PlEntry ple : invListEntry.pl) {
                filter.merge(ple.documentId, 1, Integer::sum);
            }
        }
        return filter;
    }

    // TODO TESTING
    public int getTotalDocuments() {
        int totalDocuments = 0;
        for (HashMap<Integer, InvertedListEntry> invList : nodeInvListStorage.values()) {
            for (InvertedListEntry entry : invList.values()) {
                totalDocuments += entry.pl.size();
            }
        }
        return totalDocuments;
    }

    //TODO TESTING
    public int getDocumentFrequency(int term) {
        int frequency = 0;
        for (HashMap<Integer, InvertedListEntry> nodeInvList : nodeInvListStorage.values()) {
            InvertedListEntry entry = nodeInvList.get(term);
            if (entry != null) {
                frequency += entry.pl.size();
            }
        }
        return frequency;
    }
}

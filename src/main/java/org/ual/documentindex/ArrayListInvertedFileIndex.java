package org.ual.documentindex;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.storage.WeightEntry;
import sun.reflect.generics.reflectiveObjects.NotImplementedException;

import java.util.*;

/**
 * Inverted file index implementation using ArrayList (Original implementation)
 */
@Deprecated
public class ArrayListInvertedFileIndex implements IDocumentIndex{
    protected HashMap<Integer, ArrayList<InvertedListEntry>> nodeInvListStorage; // Inverted lists stored by node ID
    //protected ArrayList<InvertedListEntry> invertedList; // Inverted list content

    protected int numberOfClusters = 0;

    private static final Logger logger = LogManager.getLogger(ArrayListInvertedFileIndex.class);

    public ArrayListInvertedFileIndex(int numberOfClusters) {
        nodeInvListStorage = new HashMap<>();
        this.numberOfClusters = numberOfClusters;
    }



    public void create(int nodeId) {
        //invertedList = new ArrayList<>();
        nodeInvListStorage.put(nodeId, new ArrayList<>());
    }

//    public void load(int nodeId) {
//        invertedList = nodeInvListStorage.get(nodeId);
//    }


    public void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document) {
        ArrayList<InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        for (WeightEntry docEntry : document) {
            InvertedListEntry invListEntry = new InvertedListEntry(docEntry.word);
            int loc = Collections.binarySearch(invertedList, invListEntry, new InvertedListEntryComparator());

            PlEntry plEntry = new PlEntry(docId, docEntry.weight);

            if (loc >= 0) {
                // Term already exists in the inverted list
                invListEntry = invertedList.get(loc);
            } else {
                // Term does not exist, insert at the appropriate position
                invertedList.add((-loc - 1), invListEntry);
            }

            invListEntry.add(plEntry);
        }
    }


    public void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document, int cluster) {
        ArrayList<InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        for (WeightEntry docEntry : document) {
            InvertedListEntry invListEntry = new InvertedListEntry(docEntry.word);
            int loc = Collections.binarySearch(invertedList, invListEntry, new InvertedListEntryComparator());

            PlEntry plEntry = new PlEntry(docId, docEntry.weight, cluster);

            if (loc >= 0) {
                // Term already exists in the inverted list
                invListEntry = invertedList.get(loc);
            } else {
                // Term does not exist, insert at the appropriate position
                invertedList.add((-loc - 1), invListEntry);
            }

            invListEntry.add(plEntry);
        }
    }


    public ArrayList<WeightEntry> store(int nodeId) {
        ArrayList<WeightEntry> pseudoDoc = new ArrayList<>();
        ArrayList<InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);

        for (InvertedListEntry invListEntry : invertedList) {
            double maxWeight = Double.NEGATIVE_INFINITY;
            for (PlEntry plEntry : invListEntry.pl) {
                maxWeight = Math.max(maxWeight, plEntry.weight);
            }

            pseudoDoc.add(new WeightEntry(invListEntry.term, maxWeight));
        }

        // This seems unnecessary as we're putting back the same list we retrieved
        // and then clearing a local variable that won't affect the stored list
        //nodeInvListStorage.put(nodeId, new ArrayList<>(invertedList));
        //invertedList.clear();

        return pseudoDoc;
    }


    public ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId) {
        // Initialize empty lists for each cluster
        ArrayList<ArrayList<WeightEntry>> pseudoDoc = new ArrayList<>(numberOfClusters);
        for (int i = 0; i < numberOfClusters; i++) {
            pseudoDoc.add(new ArrayList<>());
        }

        // Retrieve inverted list for the node
        ArrayList<InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);

        // Process each term in the inverted list
        for (InvertedListEntry invListEntry : invertedList) {
            // Track maximum weight for this term in each cluster
            double[] maxWeight = new double[numberOfClusters];
            Arrays.fill(maxWeight, Double.NEGATIVE_INFINITY);

            // Find max weight for each cluster
            for (PlEntry plEntry : invListEntry.pl) {
                maxWeight[plEntry.cluster] = Math.max(maxWeight[plEntry.cluster], plEntry.weight);

                logger.debug("Term: {} - DocID: {} - Cluster: {} - Weight: {}",
                         invListEntry.term, plEntry.documentId, plEntry.cluster, plEntry.weight);
            }

            // Create weight entries for each cluster where this term appears
            for (int j = 0; j < maxWeight.length; j++) {
                if (maxWeight[j] != Double.NEGATIVE_INFINITY) {
                    pseudoDoc.get(j).add(new WeightEntry(invListEntry.term, maxWeight[j]));
                }
            }
        }

        return pseudoDoc;
    }

    @Override
    public HashMap<Integer, Double> calculateTextualRelevancy(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights, SimilarityType similarityType) {
        throw new NotImplementedException();
    }

    @Override
    public HashMap<Integer, Double> calculateTextualRelevancyClusterEnhance(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights, SimilarityType similarityType) {
        throw new NotImplementedException();
    }

    public HashMap<Integer, Double> calculateTextualRelevancy(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights) {
        throw new NotImplementedException();
    }

    public HashMap<Integer, Double> calculateTextualRelevancyClusterEnhance(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights) {
        throw new NotImplementedException();
    }


    /**
     * Retrieves the posting list for a given keyword in a specific node
     * @param nodeId ID of the node containing the inverted list
     * @param keyword The term ID to look up
     * @return List of posting entries for the keyword, or empty list if not found
     */
    public ArrayList<PlEntry> read(int nodeId, int keyword) {
        ArrayList<InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        if (invertedList == null) {
            return new ArrayList<>(); // Return empty list if node doesn't exist
        }

        InvertedListEntry invListEntry = new InvertedListEntry(keyword);
        int loc = Collections.binarySearch(invertedList, invListEntry, new InvertedListEntryComparator());

        if (loc >= 0) {
            return new ArrayList<>(invertedList.get(loc).pl);
        } else {
            return new ArrayList<>(); // Return empty list instead of null
        }
    }


    /**
     * Calculates the total similarity of each document (node), where weights are calculated summing over
     * the weight of the terms that matches the query keywords.
     *
     * @param nodeId ID of the node containing the inverted list
     * @param keywords List of keyword term IDs to search for
     * @return A map of (document ID, similarity) pairs
     */
    @Deprecated
    public HashMap<Integer, Double> rankingSum(int nodeId, ArrayList<Integer> keywords) {
        HashMap<Integer, Double> filter = new HashMap<>();

        for (Integer keyword : keywords) {
            ArrayList<PlEntry> docList = read(nodeId, keyword);
            if (docList == null || docList.isEmpty()) {
                continue;
            }

            for (PlEntry ple : docList) {
                double currentSimilarity = filter.getOrDefault(ple.documentId, 0.0);
                filter.put(ple.documentId, currentSimilarity + ple.weight);
            }
        }
        return filter;
    }


    /**
     * Calculates the total similarity of each document (node). The 'keywords' parameter contains a keyword -> weight
     * mapping.
     *
     * Corresponding tree must be loaded by using load(treeId) before calling this method.
     *
     * @return A map of (document ID, similarity) pairs
     */
    public HashMap<Integer, Double> rankingSum(int nodeId, List<Integer> keywords, List<Double> keywordWeights) {
        HashMap<Integer, Double> documentScores = new HashMap<>();

        for (int i = 0; i < keywords.size(); i++) {
            int keyword = keywords.get(i);
            double weight = keywordWeights.get(i);

            ArrayList<PlEntry> docList = read(nodeId, keyword);
            if (docList == null || docList.isEmpty()) {
                continue;
            }

            for (PlEntry ple : docList) {
                // Update document similarity score using getOrDefault for cleaner code
                double currentScore = documentScores.getOrDefault(ple.documentId, 0.0);
                documentScores.put(ple.documentId, currentScore + weight);
            }
        }

        return documentScores;
    }


    public HashMap<Integer, Double> rankingSumClusterEnhance(int nodeId, List<Integer> keywords, List<Double> keywordWeights) {
        // First pass: Calculate similarity scores per document-cluster combination
        HashMap<String, Double> documentClusterScores = new HashMap<>();

        // Process each keyword with its weight
        for (int i = 0; i < keywords.size(); i++) {
            int keyword = keywords.get(i);
            double keywordWeight = keywordWeights.get(i);

            ArrayList<PlEntry> postingList = read(nodeId, keyword);
            if (postingList == null || postingList.isEmpty()) {
                continue;
            }

            // Process each document entry in the posting list
            for (PlEntry entry : postingList) {
                // Create composite key using document ID and cluster
                String documentClusterKey = entry.documentId + "," + entry.cluster;

                // Update similarity score
                double currentScore = documentClusterScores.getOrDefault(documentClusterKey, 0.0);
                documentClusterScores.put(documentClusterKey, currentScore + keywordWeight);
            }
        }

        // Second pass: For each document, keep only the highest score across all clusters
        HashMap<Integer, Double> documentBestScores = new HashMap<>();

        for (Map.Entry<String, Double> entry : documentClusterScores.entrySet()) {
            String[] parts = entry.getKey().split(",");
            int documentId = Integer.parseInt(parts[0]);
            double score = entry.getValue();

            // Keep the highest score for each document
            documentBestScores.compute(documentId, (id, existingScore) ->
                existingScore == null ? score : Math.max(existingScore, score));
        }

        return documentBestScores;
    }

    public HashMap<Integer, Double> rankingSumClusterEnhance(int nodeId, List<Integer> keywords) {
        // First pass: Calculate similarity scores per document-cluster combination
        HashMap<String, Double> documentClusterScores = new HashMap<>();

        // Process each keyword
        for (Integer keyword : keywords) {
            ArrayList<PlEntry> postingList = read(nodeId, keyword);
            if (postingList == null || postingList.isEmpty()) {
                continue;
            }

            // Process each document entry in the posting list
            for (PlEntry entry : postingList) {
                // Create composite key using document ID and cluster
                String documentClusterKey = entry.documentId + "," + entry.cluster;

                // Update similarity score
                double currentScore = documentClusterScores.getOrDefault(documentClusterKey, 0.0);
                documentClusterScores.put(documentClusterKey, currentScore + entry.weight);
            }
        }

        // Second pass: For each document, keep only the highest score across all clusters
        HashMap<Integer, Double> documentBestScores = new HashMap<>();

        for (Map.Entry<String, Double> entry : documentClusterScores.entrySet()) {
            String[] parts = entry.getKey().split(",");
            int documentId = Integer.parseInt(parts[0]);
            double score = entry.getValue();

            // Keep only the highest score for each document
            if (!documentBestScores.containsKey(documentId) || documentBestScores.get(documentId) < score) {
                documentBestScores.put(documentId, score);
            }
        }

        return documentBestScores;
    }


    /**
     * Creates a boolean filter by counting keyword matches for documents
     * @param nodeId ID of the node containing the inverted list
     * @param keywords List of keyword term IDs to search for
     * @return A map with document IDs as keys and the count of matching keywords as values
     */
    public HashMap<Integer, Integer> booleanFilter(int nodeId, ArrayList<Integer> keywords) {
        HashMap<Integer, Integer> matchCounts = new HashMap<>();

        // The invertedList variable is declared but not used in this method
        ArrayList<InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);

        for (Integer keyword : keywords) {
            ArrayList<PlEntry> docList = read(nodeId, keyword);
            if (docList.isEmpty()) {  // The read method never returns null
                continue;
            }

            for (PlEntry entry : docList) {
                // Increment match count for this document using compute
                matchCounts.compute(entry.documentId, (id, count) ->
                    count == null ? 1 : count + 1);
            }
        }

        return matchCounts;
    }

    // TODO TESTING
    public int getTotalDocuments() {
        int totalDocuments = 0;
        for (ArrayList<InvertedListEntry> invList : nodeInvListStorage.values()) {
            for (InvertedListEntry entry : invList) {
                totalDocuments += entry.pl.size();
            }
        }
        return totalDocuments;
    }

    //TODO TESTING
    public int getDocumentFrequency(int term) {
        int frequency = 0;
        for (ArrayList<InvertedListEntry> nodeInvList : nodeInvListStorage.values()) {
            for (InvertedListEntry entry : nodeInvList) {
                if (entry.term == term) {
                    frequency += entry.pl.size();
                }
            }
        }
        return frequency;
    }
}

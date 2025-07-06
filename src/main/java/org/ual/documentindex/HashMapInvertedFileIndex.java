package org.ual.documentindex;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.storage.WeightEntry;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class HashMapInvertedFileIndex implements IDocumentIndex {
    private static final Logger logger = LogManager.getLogger(HashMapInvertedFileIndex.class);

    /**
     * Thread-safe storage for inverted lists, organized by node ID.
     * - Key (Integer): Node ID in the tree structure
     * - Value (HashMap): Maps terms (Integer) to their inverted list entries (InvertedListEntry)
     * Uses ConcurrentHashMap to ensure thread-safety during concurrent access.
     */
    protected ConcurrentHashMap<Integer, HashMap<Integer, InvertedListEntry>> nodeInvListStorage;

    protected int numberOfClusters = 0;


    /**
     * Constructor for HashMapInvertedFileIndex.
     * Initializes the storage for inverted lists and sets the number of clusters.
     *
     * @param numberOfClusters The number of clusters to be used in the index.
     */
    public HashMapInvertedFileIndex(int numberOfClusters) {
        nodeInvListStorage = new ConcurrentHashMap<>();
        this.numberOfClusters = numberOfClusters;
    }


    /**
      * Initializes a new, empty inverted list for the specified node.
      * This method creates a mapping for the given `nodeId` in the internal storage,
      * allowing documents to be added to the node's inverted index.
      *
      * @param nodeId the unique identifier of the node for which to create the inverted list
      */
    public void create(int nodeId) {
        nodeInvListStorage.put(nodeId, new HashMap<>());
    }


    /**
     * Adds a document to the inverted index for a specific node.
     * Each term in the document is added to the node's inverted list with its corresponding weight.
     *
     * @param nodeId   the ID of the node where the document should be indexed
     * @param docId    the unique identifier of the document being added
     * @param document the list of weighted terms representing the document content
     * @throws IllegalArgumentException if the specified node doesn't exist in the index
     */
    public void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document) {
        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        if (invertedList == null) {
            throw new IllegalArgumentException("Node " + nodeId + " not found in the index");
        }

        for (WeightEntry term : document) {
            InvertedListEntry invListEntry = invertedList.computeIfAbsent(
                term.word,
                k -> new InvertedListEntry(term.word)
            );
            PlEntry postingEntry = new PlEntry(docId, term.weight);
            invListEntry.add(postingEntry);
        }
    }


    /**
     * Adds a document to the inverted index for a specific node with cluster information.
     * Each term in the document is added to the node's inverted list with its corresponding weight
     * and cluster assignment.
     *
     * @param nodeId   the ID of the node where the document should be indexed
     * @param docId    the unique identifier of the document being added
     * @param document the list of weighted terms representing the document content
     * @param cluster  the cluster ID to which this document belongs
     * @throws IllegalArgumentException if the specified node doesn't exist in the index
     */
    public void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document, int cluster) {
        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        if (invertedList == null) {
            throw new IllegalArgumentException("Node " + nodeId + " not found in the index");
        }

        for (WeightEntry docEntry : document) {
            InvertedListEntry invListEntry = invertedList.computeIfAbsent(
                docEntry.word,
                k -> new InvertedListEntry(docEntry.word)
            );
            PlEntry plEntry = new PlEntry(docId, docEntry.weight, cluster);
            invListEntry.add(plEntry);
        }
    }


    /**
     * Stores the inverted list for a node as a collection of pseudo-documents.
     * Each pseudo-document contains the maximum weight for each term in that node's inverted list.
     *
     * @param nodeId The ID of the node whose inverted list should be stored
     * @return A list of pseudo-documents, where each document is represented by its term and maximum weight
     */
    public ArrayList<WeightEntry> store(int nodeId) {
        ArrayList<WeightEntry> pseudoDoc = new ArrayList<>();
        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);

        if (invertedList == null) {
            logger.warn("Inverted list for nodeId {} not found during store operation.", nodeId);
            return pseudoDoc;
        }

        // Extract maximum weights for each term
        for (InvertedListEntry invListEntry : invertedList.values()) {
            double maxWeight = invListEntry.pl.stream()
                    .mapToDouble(plEntry -> plEntry.weight)
                    .max()
                    .orElse(Double.NEGATIVE_INFINITY);

            pseudoDoc.add(new WeightEntry(invListEntry.term, maxWeight));
        }

        // No need to create a new copy as we're not modifying the structure
        // nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));

        return pseudoDoc;
    }


    // TODO MAKE THIS THE DEFAULT METHOD
    /**
     * Stores the inverted list for a node as a collection of cluster-specific pseudo-documents.
     * Each pseudo-document contains the maximum weight for each term in that cluster.
     *
     * @param nodeId The ID of the node whose inverted list should be stored
     * @return A list of cluster-specific pseudo-documents
     */
    public ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId) {
        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);

        if (invertedList == null) {
            logger.warn("Inverted list for nodeId {} not found during storeClusterEnhance operation.", nodeId);
            return new ArrayList<>();
        }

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

            // Find max weights per cluster in a single pass
            for (PlEntry plEntry : invListEntry.pl) {
                int cluster = plEntry.cluster;
                if (cluster >= 0 && cluster < numberOfClusters) { // Bounds check
                    if (plEntry.weight > maxWeight[cluster]) {
                        maxWeight[cluster] = plEntry.weight;
                    }
                } else {
                    logger.warn("Invalid cluster index {} for documentId {} and term {} during storeClusterEnhance.",
                               cluster, plEntry.documentId, invListEntry.term);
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

        // No need to create a new copy as we're not modifying the structure
        // nodeInvListStorage.put(nodeId, new HashMap<>(invertedList));

        return pseudoDoc;
    }


    /**
      * Calculates document scores based on a simple weighted sum of matching terms.
      * This implementation is optimized to avoid unnecessary memory allocations by directly
      * accessing posting lists. Each document's score is the sum of its term weights
      * for all matching query terms.
      *
      * @param nodeId   ID of the node containing the inverted list to search
      * @param keywords List of term IDs to search for in the inverted list
      * @return A HashMap mapping document IDs to their accumulated scores
      * @deprecated Use {@link #rankingSum(int, List, List)} instead which supports query term weights
      */
    @Override
    @Deprecated
    public HashMap<Integer, Double> rankingSum(int nodeId, ArrayList<Integer> keywords) {
        // Result map: document ID -> accumulated score
        HashMap<Integer, Double> documentScores = new HashMap<>();

        // Retrieve the inverted list for the given node
        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        if (invertedList == null) {
            logger.debug("No inverted list found for node: {}", nodeId);
            return documentScores;
        }

        // Process each keyword and accumulate scores
        for (Integer keyword : keywords) {
            InvertedListEntry invListEntry = invertedList.get(keyword);
            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                continue;
            }

            // For each document containing this keyword, add its weight to the score
            for (PlEntry postingEntry : invListEntry.pl) {
                documentScores.merge(postingEntry.documentId, postingEntry.weight, Double::sum);
            }
        }
        return documentScores;
    }


    /**
      * Optimized rankingSum implementation that calculates weighted document scores.
      * This method avoids copying posting lists for better memory efficiency and performance.
      * It computes a weighted sum score for each document based on term occurrence and query weights.
      *
      * @param nodeId         ID of the node containing the inverted list to search in
      * @param keywords       List of term IDs (integers) to search for in the inverted list
      * @param keywordWeights List of weights for each keyword in the query, must match keywords list length
      * @return A HashMap mapping document IDs to their accumulated scores, where each score is
      *         the sum of (query term weight × document term weight) for all matching terms
      */
    @Override
    public HashMap<Integer, Double> rankingSum(int nodeId, List<Integer> keywords, List<Double> keywordWeights) {
        HashMap<Integer, Double> filter = new HashMap<>();
        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        if (invertedList == null) {
            return filter;
        }

        for (int i = 0; i < keywords.size(); i++) {
            int keyword = keywords.get(i);
            double weight = keywordWeights.get(i); // This is the query keyword's weight

            InvertedListEntry invListEntry = invertedList.get(keyword);
            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                continue;
            }

            for (PlEntry ple : invListEntry.pl) { // Iterate directly
                filter.merge(ple.documentId, weight, Double::sum);
            }
        }
        return filter;
    }


    /**
       * Enhanced `rankingSum` that considers document clusters for scoring.
       * Calculates weighted document scores while taking into account cluster assignments.
       * <p>
       * For each document:
       * <ol>
       *   <li>Computes separate scores for each cluster the document belongs to.</li>
       *   <li>Returns the maximum score across all clusters as the final score.</li>
       *   <li>Falls back to standard `rankingSum` if {@code numberOfClusters <= 0}.</li>
       * </ol>
       *
       * @param nodeId         the ID of the node containing the inverted list to search in
       * @param keywords       the list of term IDs (integers) to search for in the inverted list
       * @param keywordWeights the list of weights for the query terms, must match keywords list length
       * @return a {@link HashMap} mapping document IDs to their maximum scores across all clusters,
       *         where each score represents the highest weighted sum of matching terms in any cluster
       * @see #rankingSum(int, List, List) for the non-cluster-aware version
       */
    @Override
    public HashMap<Integer, Double> rankingSumClusterEnhance(int nodeId, List<Integer> keywords, List<Double> keywordWeights) {
        HashMap<Integer, Double> filterFinal = new HashMap<>();
        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        if (invertedList == null) {
            return filterFinal;
        }

        // If numberOfClusters is not positive, use standard rankingSum as fallback
        if (this.numberOfClusters <= 0) {
            logger.warn("rankingSumClusterEnhance called with numberOfClusters <= 0. Falling back to standard rankingSum.");
            return rankingSum(nodeId, keywords, keywordWeights);
        }

        // Stores docId -> array_of_scores_per_cluster
        HashMap<Integer, double[]> docClusterScores = new HashMap<>();

        // Process each keyword
        for (int j = 0; j < keywords.size(); j++) {
            int word = keywords.get(j);
            double keywordQueryWeight = keywordWeights.get(j);

            InvertedListEntry invListEntry = invertedList.get(word);
            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                continue;
            }

            // Process each posting list entry for this keyword
            for (PlEntry ple : invListEntry.pl) {
                if (ple.cluster < 0 || ple.cluster >= this.numberOfClusters) {
                    logger.warn("Invalid cluster ID {} for document {}, term {}. Skipping entry.",
                               ple.cluster, ple.documentId, word);
                    continue;
                }
                // Add score to the appropriate cluster for this document
                double[] scoresForDoc = docClusterScores.computeIfAbsent(ple.documentId,
                                                                        k -> new double[this.numberOfClusters]);
                scoresForDoc[ple.cluster] += keywordQueryWeight;
            }
        }

        // Find the maximum score across clusters for each document
        for (Map.Entry<Integer, double[]> entry : docClusterScores.entrySet()) {
            int docId = entry.getKey();
            double[] scores = entry.getValue();
            double maxScore = Arrays.stream(scores).max().orElse(0.0);

            if (maxScore > 0) {
                filterFinal.put(docId, maxScore);
            }
        }

        return filterFinal;
    }


    /**
     * Performs boolean filtering on documents in a specified node using a list of keywords.
     * For each document containing any of the keywords, the method counts how many
     * of the requested keywords appear in that document.
     *
     * @param nodeId   ID of the node containing the inverted list
     * @param keywords List of term IDs to search for
     * @return A map where keys are document IDs and values are the count of matched keywords
     */
    @Override
    public HashMap<Integer, Integer> booleanFilter(int nodeId, ArrayList<Integer> keywords) {
        HashMap<Integer, Integer> matchCounts = new HashMap<>();

        HashMap<Integer, InvertedListEntry> invertedList = nodeInvListStorage.get(nodeId);
        if (invertedList == null) {
            logger.warn("Inverted list for nodeId {} not found in booleanFilter.", nodeId);
            return matchCounts;
        }

        for (int termId : keywords) {
            InvertedListEntry invListEntry = invertedList.get(termId);
            if (invListEntry == null || invListEntry.pl == null || invListEntry.pl.isEmpty()) {
                continue;
            }

            for (PlEntry postingEntry : invListEntry.pl) {
                matchCounts.merge(postingEntry.documentId, 1, Integer::sum);
            }
        }

        return matchCounts;
    }


    //======================================================
    // Textual Relevancy Calculation
    //======================================================

    /**
      * Calculates the textual relevancy scores between two nodes based on their inverted lists.
      * This method computes a weighted sum of scores for documents that match the specified keywords
      * by combining the inverted lists from both nodes.
      *<p>
      * For each document D and keyword K:
      * score(D) = sum(weight(K) * termWeight(D,K))
      * where weight(K) is the query weight and termWeight(D,K) is the document's term weight.
      *
      * @param nodeId1        ID of the first node
      * @param nodeId2        ID of the second node
      * @param keywords       List of term IDs to search for in both nodes
      * @param keywordWeights List of weights corresponding to each keyword in the query
      * @return A map where keys are document IDs and values are their combined relevancy scores.
      *         Documents not containing any keywords will be excluded from the results.
      */
    @Override
    public HashMap<Integer, Double> calculateTextualRelevancy(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights) {
        HashMap<Integer, InvertedListEntry> list1 = nodeInvListStorage.get(nodeId1);
        HashMap<Integer, InvertedListEntry> list2 = nodeInvListStorage.get(nodeId2);

        // Early return if either list is null
        if (list1 == null && list2 == null) {
            return new HashMap<>();
        }

        HashMap<Integer, Double> relevancyScores = new HashMap<>();

        // Process keywords for each list separately to avoid unnecessary merging
        if (list1 != null) {
            processKeywordsForList(list1, keywords, keywordWeights, relevancyScores);
        }

        if (list2 != null && nodeId1 != nodeId2) {
            processKeywordsForList(list2, keywords, keywordWeights, relevancyScores);
        }

        return relevancyScores;
    }


    /**
      * Processes keywords for a given inverted list and updates relevancy scores.
      * This method iterates through the keywords, retrieves their postings from the inverted list,
      * and accumulates scores for each document based on the term weights.
      *
      * @param invertedList    The inverted list to process
      * @param keywords        List of term IDs to search for
      * @param keywordWeights  List of weights corresponding to each keyword
      * @param relevancyScores Map to accumulate relevancy scores for documents
      */
    private void processKeywordsForList(HashMap<Integer, InvertedListEntry> invertedList,
                                       List<Integer> keywords, List<Double> keywordWeights,
                                       HashMap<Integer, Double> relevancyScores) {
        for (int i = 0; i < keywords.size(); i++) {
            int keyword = keywords.get(i);
            double weight = keywordWeights.get(i);

            InvertedListEntry entry = invertedList.get(keyword);
            if (entry == null || entry.pl.isEmpty()) {
                continue;
            }

            for (PlEntry posting : entry.pl) {
                relevancyScores.merge(posting.documentId, posting.weight * weight, Double::sum);
            }
        }
    }

    /**
      * Calculates the textual relevancy scores between two nodes with cluster enhancement.
      * This method computes a weighted sum of scores for documents that match the specified keywords
      * by combining the inverted lists from both nodes, considering document clusters.
      * <p>
      * For each document D and keyword K:
      * score(D) = max(clusterScore(D, K)) for all clusters
      * where clusterScore(D, K) is the score for document D in cluster C for keyword K.
      *
      * @param nodeId1        ID of the first node
      * @param nodeId2        ID of the second node
      * @param keywords       List of term IDs to search for in both nodes
      * @param keywordWeights List of weights corresponding to each keyword in the query
      * @return A map where keys are document IDs and values are their combined relevancy scores.
      *         Documents not containing any keywords will be excluded from the results.
      */
    @Override
    public HashMap<Integer, Double> calculateTextualRelevancyClusterEnhance(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights) {
        HashMap<Integer, InvertedListEntry> list1 = nodeInvListStorage.get(nodeId1);
        HashMap<Integer, InvertedListEntry> list2 = nodeInvListStorage.get(nodeId2);

        // Early return if either list is null
        if (list1 == null && list2 == null) {
            return new HashMap<>();
        }

        // If numberOfClusters is not positive, use standard calculateTextualRelevancy as fallback
        if (this.numberOfClusters <= 0) {
            logger.warn("calculateTextualRelevancyClusterEnhance called with numberOfClusters <= 0. Falling back to standard calculateTextualRelevancy.");
            return calculateTextualRelevancy(nodeId1, nodeId2, keywords, keywordWeights);
        }

        HashMap<Integer, Double> relevancyScores = new HashMap<>();

        // Process keywords for each list separately to avoid unnecessary merging
        if (list1 != null) {
            processKeywordsForListClusterEnhance(list1, keywords, keywordWeights, relevancyScores);
        }

        if (list2 != null && nodeId1 != nodeId2) {
            processKeywordsForListClusterEnhance(list2, keywords, keywordWeights, relevancyScores);
        }

        return relevancyScores;
    }


    /**
     * Processes keywords for a given inverted list with cluster enhancement and updates relevancy scores.
     * This method iterates through the keywords, retrieves their postings from the inverted list,
     * and accumulates scores for each document based on the term weights and cluster assignments.
     *
     * @param invertedList    The inverted list to process
     * @param keywords        List of term IDs to search for
     * @param keywordWeights  List of weights corresponding to each keyword
     * @param relevancyScores Map to accumulate relevancy scores for documents
     */
    private void processKeywordsForListClusterEnhance(HashMap<Integer, InvertedListEntry> invertedList,
                                                      List<Integer> keywords, List<Double> keywordWeights,
                                                      HashMap<Integer, Double> relevancyScores) {
        // Stores docId -> array_of_scores_per_cluster
        HashMap<Integer, double[]> docClusterScores = new HashMap<>();

        for (int i = 0; i < keywords.size(); i++) {
            int keyword = keywords.get(i);
            double weight = keywordWeights.get(i);

            InvertedListEntry entry = invertedList.get(keyword);
            if (entry == null || entry.pl.isEmpty()) {
                continue;
            }

            for (PlEntry posting : entry.pl) {
                if (posting.cluster < 0 || posting.cluster >= this.numberOfClusters) {
                    logger.warn("Invalid cluster ID {} for document {}, term {}. Skipping entry.",
                            posting.cluster, posting.documentId, keyword);
                    continue;
                }

                // Add score to the appropriate cluster for this document
                double[] scoresForDoc = docClusterScores.computeIfAbsent(posting.documentId,
                        k -> new double[this.numberOfClusters]);
                scoresForDoc[posting.cluster] += posting.weight * weight;
            }
        }

        // Find the maximum score across clusters for each document
        for (Map.Entry<Integer, double[]> entry : docClusterScores.entrySet()) {
            int docId = entry.getKey();
            double[] scores = entry.getValue();
            double maxScore = Arrays.stream(scores).max().orElse(0.0);

            if (maxScore > 0) {
                relevancyScores.merge(docId, maxScore, Double::sum);
            }
        }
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

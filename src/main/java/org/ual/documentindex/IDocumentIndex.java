package org.ual.documentindex;

import org.ual.spatialindex.storage.WeightEntry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Interface for document index
 */
public interface IDocumentIndex {
    void create(int nodeId);
    //void load(int nodeId);
    void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document);
    void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document, int cluster);
    ArrayList<WeightEntry> store(int nodeId);
//    @Deprecated
//    ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId);
//    @Deprecated
//    ArrayList<ArrayList<WeightEntry>> storeClusterEnhanceDIRTree(int nodeId);
    //ArrayList<PlEntry> read(int keyword);
    HashMap<Integer, Double> rankingSum(int nodeId, ArrayList<Integer> keywords);
    HashMap<Integer, Double> rankingSum(int nodeId, List<Integer> keywords, List<Double> keywordWeights);
    HashMap<Integer, Double> rankingSumClusterEnhance(int nodeId, List<Integer> keywords, List<Double> keywordWeights);
    HashMap<Integer, Integer> booleanFilter(int nodeId, ArrayList<Integer> keywords);

    //ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId, int numberOfClusters);
    ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId);

    //HashMap<Integer, Double> calculateTextualRelevancy(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights);

    //HashMap<Integer, Double> calculateTextualRelevancyClusterEnhance(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights);

    HashMap<Integer, Double> calculateTextualRelevancy(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights, SimilarityType similarityType);

    HashMap<Integer, Double> calculateTextualRelevancyClusterEnhance(int nodeId1, int nodeId2, List<Integer> keywords, List<Double> keywordWeights, SimilarityType similarityType);
}

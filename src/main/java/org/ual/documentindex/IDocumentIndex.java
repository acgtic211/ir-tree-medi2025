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
    void load(int nodeId);
    void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document);
    void addDocument(int nodeId, int docId, ArrayList<WeightEntry> document, int cluster);
    ArrayList<WeightEntry> store(int nodeId);
//    @Deprecated
//    ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeId);
//    @Deprecated
//    ArrayList<ArrayList<WeightEntry>> storeClusterEnhanceDIRTree(int nodeId);
    ArrayList<PlEntry> read(int keyword);
    HashMap<Integer, Double> rankingSum(ArrayList<Integer> keywords);
    HashMap<Integer, Double> rankingSum(List<Integer> keywords, List<Double> keywordWeights);
    HashMap<Integer, Double> rankingSumClusterEnhance(List<Integer> keywords, List<Double> keywordWeights);
    HashMap<Integer, Integer> booleanFilter(int treeId, ArrayList<Integer> keywords);

    ArrayList<ArrayList<WeightEntry>> storeClusterEnhance(int nodeID, int numberOfClusters);
}

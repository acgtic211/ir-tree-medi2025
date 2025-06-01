package org.ual.spatiotextualindex.cirtree;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.documentindex.IDocumentIndex;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtreebase.BaseNode;
import org.ual.spatialindex.storage.IStore;
import org.ual.spatialindex.storage.WeightEntry;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;
import org.ual.spatiotextualindex.irtreebase.IRTreeBase;

import java.util.ArrayList;
import java.util.HashMap;

public class CIRTree extends IRTreeBase {
    private static final Logger logger = LogManager.getLogger(CIRTree.class);

    //protected int numOfClusters;

    public CIRTree(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);


    }

    public ArrayList<ArrayList<WeightEntry>> createCIRTree(HashMap<Integer, Integer> clusterTree, IStore ds, IDocumentIndex invertedFile) {
        // Implementation for creating the CIRTree
        // This method should initialize the CIRTree structure and set up any necessary parameters
        // based on the provided dataset and inverted file.
        BaseNode node = readNode(rootID);
        return cirTraversal(clusterTree, ds, invertedFile, node);
    }

    private ArrayList<ArrayList<WeightEntry>> cirTraversal(HashMap<Integer, Integer> clusterTree, IStore ds, IDocumentIndex invertedFile, BaseNode node) {
        if (node.getLevel() == 0) {
            invertedFile.create(node.getIdentifier());

            int child;
            for (child = 0; child < node.getChildrenCount(); child++) {
                int docID = node.getChildIdentifier(child);

                ArrayList<WeightEntry> document = ds.read(docID).weights;
                if (document == null) {
                    logger.error("Couldn't find document {}", docID);
                    System.exit(-1);
                }

                Integer var = clusterTree.get(docID);
                if (var == null) {
                    logger.error("Couldn't find cluster for {}", docID);
                    System.exit(-1);
                }

                int cluster = var;
                logger.debug("Adding DOC => nodeID: {} docID: {} DOC: {} Cluster: {}", node.getIdentifier(), docID, document, cluster);
                invertedFile.addDocument(node.getIdentifier(), docID, document, cluster);
            }
            ArrayList<ArrayList<WeightEntry>> pseudoDoc = invertedFile.storeClusterEnhance(node.getIdentifier(), numberOfClusters);
            return pseudoDoc;

        } else {
            invertedFile.create(node.getIdentifier());
            logger.debug("Processing index node: {}", node.getIdentifier());

            int child;
            for (child = 0; child < node.getChildrenCount(); child++) {
                BaseNode nn = readNode(node.getChildIdentifier(child));
                //tempHashMap = new HashMap(invertedFile.getInvertedLists()); // FIX
                ArrayList<ArrayList<WeightEntry>> pseudoDoc = cirTraversal(clusterTree, ds, invertedFile, nn);
                int docID = node.getChildIdentifier(child);

                if (pseudoDoc == null) {
                    logger.error("Couldn't find document {}", docID);
                    System.exit(-1);

                }

                for (int i = 0; i < pseudoDoc.size(); i++) {
                    if (pseudoDoc.get(i).isEmpty())
                        continue;
                    invertedFile.addDocument(node.getIdentifier(), docID, pseudoDoc.get(i), i);
                    logger.debug("Adding inner DOC: {} - NodeID: {}", docID, node.getIdentifier());
                }
            }
            ArrayList<ArrayList<WeightEntry>> pseudoDoc = invertedFile.storeClusterEnhance(node.getIdentifier(), numberOfClusters);
            //tempHashMap = new HashMap(invertedFile.getInvertedLists()); // FIX
            return pseudoDoc;
        }
    }
}

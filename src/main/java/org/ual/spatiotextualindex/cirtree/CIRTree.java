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

/**
   * A Cluster-based Inverted R-tree (CIR-tree) implementation that extends the IR-tree base structure.
   * The CIR-tree organizes spatial data into clusters and maintains inverted files at each node
   * to support efficient spatial keyword queries. It processes documents based on their spatial
   * locations and textual content, creating pseudo-documents for internal nodes using cluster information.
   * <p>
   * This implementation improves query performance by grouping similar documents into clusters,
   * reducing the search space during query execution.
   */
public class CIRTree extends IRTreeBase {
    private static final Logger logger = LogManager.getLogger(CIRTree.class);

    /**
     * Constructs a CIRTree instance with the specified property set, storage manager,
     * and dataset parameters.
     *
     * @param propertySet         The set of properties for configuring the CIRTree.
     * @param storageManager      The storage manager for handling document storage.
     * @param datasetParameters   Parameters related to the dataset being processed.
     */
    public CIRTree(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);
    }


    /**
      * Creates a CIRTree structure based on the provided cluster tree, dataset, and inverted file.
      * This method initializes and populates the CIRTree by traversing the spatial index structure
      * and creating pseudo-documents for each node based on the cluster information.
      *
      * @param clusterTree    The mapping of document IDs to their respective cluster IDs
      * @param ds             The data store containing document weight information
      * @param invertedFile   The inverted file index for managing document retrieval
      * @return              A list of cluster-based pseudo-documents, where each inner list
      *                      contains WeightEntry objects for a specific cluster
      * @throws IllegalArgumentException if ds or invertedFile is null
      * @throws IllegalStateException if the root node cannot be retrieved
      */
    public ArrayList<ArrayList<WeightEntry>> createCIRTree(HashMap<Integer, Integer> clusterTree, IStore ds, IDocumentIndex invertedFile) {
        if (ds == null || invertedFile == null) {
            logger.error("Data store or inverted file is null");
            throw new IllegalArgumentException("Data store and inverted file must not be null");
        }

        logger.debug("Creating CIRTree structure with root ID: {}", rootID);
        // Read the root node to start the traversal process
        BaseNode rootNode = readNode(rootID);
        if (rootNode == null) {
            logger.error("Failed to read root node with ID: {}", rootID);
            throw new IllegalStateException("Root node could not be retrieved");
        }

        logger.debug("Starting CIRTree traversal from root node: {}", rootNode.getIdentifier());
        return cirTraversal(clusterTree, ds, invertedFile, rootNode);
    }


    /**
     * Performs a recursive traversal of the tree structure to build the CIRTree.
     * This method processes each node, creating appropriate document entries based on
     * whether the node is a leaf (level 0) or an internal node.
     *
     * @param clusterTree    The mapping of document IDs to their respective cluster IDs
     * @param ds             The data store containing document weight information
     * @param invertedFile   The inverted file index for managing document retrieval
     * @param node           The current node being processed in the traversal
     * @return               A list of cluster-based pseudo-documents
     * @throws IllegalStateException if required documents or clusters cannot be found
     */
    private ArrayList<ArrayList<WeightEntry>> cirTraversal(HashMap<Integer, Integer> clusterTree, IStore ds,
                                                         IDocumentIndex invertedFile, BaseNode node) {
        // Create an entry in the inverted file for this node
        invertedFile.create(node.getIdentifier());

        if (node.getLevel() == 0) {
            // Leaf node processing
            for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
                int docID = node.getChildIdentifier(childIndex);

                ArrayList<WeightEntry> document = ds.read(docID).weights;
                if (document == null) {
                    logger.error("Couldn't find document {}", docID);
                    throw new IllegalStateException("Document " + docID + " could not be found in the data store");
                }

                Integer clusterID = clusterTree.get(docID);
                if (clusterID == null) {
                    logger.error("Couldn't find cluster for document {}", docID);
                    throw new IllegalStateException("No cluster found for document " + docID);
                }

                logger.debug("Adding DOC => nodeID: {} docID: {} DOC: {} Cluster: {}",
                            node.getIdentifier(), docID, document, clusterID);
                invertedFile.addDocument(node.getIdentifier(), docID, document, clusterID);
            }
        } else {
            // Internal node processing
            logger.debug("Processing index node: {}", node.getIdentifier());

            for (int childIndex = 0; childIndex < node.getChildrenCount(); childIndex++) {
                int childNodeID = node.getChildIdentifier(childIndex);
                BaseNode childNode = readNode(childNodeID);

                // Recursively process child node
                ArrayList<ArrayList<WeightEntry>> pseudoDocs = cirTraversal(clusterTree, ds, invertedFile, childNode);

                if (pseudoDocs == null) {
                    logger.error("Couldn't find pseudo-documents for node {}", childNodeID);
                    throw new IllegalStateException("Pseudo-documents not found for node " + childNodeID);
                }

                // Add each cluster's document to the inverted file
                for (int clusterIndex = 0; clusterIndex < pseudoDocs.size(); clusterIndex++) {
                    if (pseudoDocs.get(clusterIndex).isEmpty()) {
                        continue;
                    }
                    invertedFile.addDocument(node.getIdentifier(), childNodeID,
                                            pseudoDocs.get(clusterIndex), clusterIndex);
                    logger.debug("Adding inner DOC: {} - NodeID: {}", childNodeID, node.getIdentifier());
                }
            }
        }

        // Generate and return pseudo-documents for all clusters at this node
        //return invertedFile.storeClusterEnhance(node.getIdentifier(), numberOfClusters);
        return invertedFile.storeClusterEnhance(node.getIdentifier());
    }
}

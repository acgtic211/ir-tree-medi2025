package org.ual.spatiotextualindex.irtree;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.documentindex.IDocumentIndex;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtreebase.Node;
import org.ual.spatialindex.spatialindex.NodeEntry;
import org.ual.spatialindex.storage.IStore;
import org.ual.spatialindex.storage.WeightEntry;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;
import org.ual.spatiotextualindex.irtreebase.AbstractIRTree;

import java.util.ArrayList;
import java.util.Map;

/**
 * The IRTree class extends the IRTreeBase and provides functionality for
 * creating and traversing an IRTree structure for spatio-textual indexing.
 * It integrates spatial and textual data, allowing efficient storage and
 * retrieval of documents based on both spatial and textual attributes.
 */
public class RefactorIRTree extends AbstractIRTree {
    private static final Logger logger = LogManager.getLogger(RefactorIRTree.class);

    /**
     * Constructs an IRTree instance with the specified property set, storage manager,
     * and dataset parameters.
     *
     * @param propertySet         The set of properties for configuring the IRTree.
     * @param storageManager      The storage manager for handling document storage.
     * @param datasetParameters   Parameters related to the dataset being processed.
     */
    public RefactorIRTree(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);
    }


    /**
     * Creates an IRTree structure based on the provided dataset and inverted file.
     * This method initializes the IRTree and sets up the necessary parameters for
     * storing and retrieving documents.
     *
     * @param ds                The data store containing document weights.
     * @param invertedFile      The inverted file index for document retrieval.
     * @return                  An ArrayList of WeightEntry objects representing the
     *                          pseudo-document structure of the IRTree.
     */
    public ArrayList<WeightEntry> createIRTree(IStore ds, IDocumentIndex invertedFile) {
        if (ds == null || invertedFile == null) {
            logger.error("Data store or inverted file is null");
            throw new IllegalArgumentException("Data store and inverted file must not be null");
        }

        logger.debug("Creating IRTree structure with root ID: {}", rootID);
        // Read the root node to start the traversal process
        Node rootNode = readNode(rootID);
        if (rootNode == null) {
            logger.error("Failed to read root node with ID: {}", rootID);
            throw new IllegalStateException("Root node could not be retrieved");
        }

        // Traverse the tree starting from the root node to build the inverted file index
        return irTraversal(ds, invertedFile, rootNode);
    }


    /**
     * Traverses the IRTree recursively to build the inverted file index.
     * This method processes each node in the tree, adding documents and their
     * associated weights to the inverted file.
     *
     * @param ds                The data store containing document weights.
     * @param invertedFile      The inverted file index for document retrieval.
     * @param node                 The current node being processed in the IRTree.
     * @return                  An ArrayList of WeightEntry objects representing
     *                          the pseudo-document structure of the IRTree.
     */
    private ArrayList<WeightEntry> irTraversal(IStore ds, IDocumentIndex invertedFile, Node node) {
        // Create the inverted file entry for this node
        invertedFile.create(node.getIdentifier());

        if (node.getLevel() == 0) {
            // This is a leaf node (level 0)
            logger.debug("Processing leaf node: {}", node.getIdentifier());

            // Process each entry in the leaf node
            for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                int docID = entry.getKey();
                ArrayList<WeightEntry> document = ds.read(docID).weights;

                if (document == null) {
                    logger.error("Document not found with ID: {}", docID);
                    throw new IllegalStateException("Unable to find document " + docID);
                }

                invertedFile.addDocument(node.getIdentifier(), docID, document);
            }
        } else {
            // This is an index node (non-leaf)
            logger.debug("Processing index node: {}", node.getIdentifier());

            // Process each child node recursively
            for (Map.Entry<Integer, NodeEntry> entry : node.getNodeEntries().entrySet()) {
                int childID = entry.getKey();
                Node childNode = readNode(childID);

                if (childNode == null) {
                    logger.error("Child node not found with ID: {}", childID);
                    throw new IllegalStateException("Unable to read child node " + childID);
                }

                // Recursive call to process the child node
                ArrayList<WeightEntry> pseudoDoc = irTraversal(ds, invertedFile, childNode);

                if (pseudoDoc == null) {
                    logger.error("Pseudo-document is null for node ID: {}", childID);
                    throw new IllegalStateException("Generated pseudo-document is null for node " + childID);
                }

                invertedFile.addDocument(node.getIdentifier(), childID, pseudoDoc);
            }
        }

        // Store and return the pseudo-document for this node
        return invertedFile.store(node.getIdentifier());
    }
}

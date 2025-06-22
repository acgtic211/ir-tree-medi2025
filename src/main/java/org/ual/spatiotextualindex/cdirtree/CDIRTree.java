package org.ual.spatiotextualindex.cdirtree;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.documentindex.IDocumentIndex;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtreebase.BaseNode;
import org.ual.spatialindex.spatialindex.IShape;
import org.ual.spatialindex.spatialindex.NodeData;
import org.ual.spatialindex.spatialindex.Region;
import org.ual.spatialindex.storage.AbstractDocumentStore;
import org.ual.spatialindex.storage.WeightEntry;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;
import org.ual.spatiotextualindex.irtreebase.IRTreeBase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Stack;

/**
   * CDIRTree (Clustered Document Inverted R-Tree)
   * <p>
   * This class combines the functionality of DIRTree (Document Inverted R-Tree) and
   * CIRTree (Cluster-based Inverted R-tree) to provide a comprehensive spatial-textual
   * index structure. It extends {@link IRTreeBase} with document clustering capabilities and
   * manages document-to-node mappings to optimize spatial-textual queries.
   * <p>
   * The tree maintains document organization in clusters while preserving spatial
   * relationships, supporting efficient document retrieval through its integration
   * with document store and inverted file components.
   */
public class CDIRTree extends IRTreeBase {
    private static final Logger logger = LogManager.getLogger(CDIRTree.class);

    /**
     * Weighting factor used in R*-tree optimization for area-based node splitting decisions.
     * Controls the trade-off between minimizing area and overlap during node splits.
     * Value range: (0.0, 1.0). Lower values favor overlap minimization, higher values favor area minimization.
     */
    protected static float betaArea;

    /**
     * Maps document IDs to the set of node IDs they belong to in the tree structure.
     * Key: Document ID
     * Value: Set of node IDs containing the document
     */
    protected HashMap<Integer, HashSet<Integer>> documentNodeMapping;//doctree

    /**
     * Storage manager for document objects containing textual information and weights.
     * Handles persistence and retrieval of document data
     */
    protected AbstractDocumentStore documentStore;//objstore
    
    
    public CDIRTree(PropertySet propertySet, IStorageManager storageManager, AbstractDocumentStore documentStore, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);
        setDocumentAware(true);
        this.documentStore = documentStore;
        this.documentNodeMapping = new HashMap<>();

        setBetaArea(getFloatProperty(propertySet, "BetaArea", i -> i > 0.0f && i < 1.0f,
                "Property BetaArea must be in (0.0, 1.0)"));
    }

    /**
     * Returns the beta area factor used in R*-tree optimization.
     *
     * @return The beta area factor.
     */
    @Override
    public float getBetaArea() {
        return betaArea;
    }

    /**
     * Sets the beta area factor used in R*-tree optimization.
     * The value must be between 0.0 and 1.0.
     *
     * @param beta The beta area factor to set.
     * @throws IllegalArgumentException if beta is not in the range (0.0, 1.0).
     */
    @Override
    public void setBetaArea(float beta) {
        if (beta <= 0.0f || beta >= 1.0f) {
            throw new IllegalArgumentException("Beta must be in range (0.0, 1.0)");
        }
        betaArea = beta;
        logger.debug("Set betaArea to: {}", beta);
    }

    /**
     * Returns the document store that manages the storage and retrieval of documents.
     * The document store handles operations related to textual information and weight entries
     * for each document in the DIR-tree.
     *
     * @return The AbstractDocumentStore instance used by this DIR-tree
     */
    @Override
    public AbstractDocumentStore getDocumentStore() {
        return documentStore;
    }


    /**
     * Returns the mapping between document IDs and their containing node IDs in the CDIR-tree.
     * Each document ID maps to a set of node IDs where the document appears, enabling efficient
     * document-to-node lookup operations. This mapping is crucial for document-aware operations
     * and maintaining the document distribution across the tree structure.
     *
     * @return A HashMap mapping document IDs (Integer) to sets of node IDs (HashSet<Integer>)
     *         where each document is stored
     */
    @Override
    public HashMap<Integer, HashSet<Integer>> getDocumentNodeMapping() {
        return documentNodeMapping;
    }

    /**
     * Inserts data into the CDIRTree at the specified shape and ID.
     * This method is not supported in this implementation. Use the version with document parameter instead.
     *
     * @param data The NodeData to insert.
     * @param shape The shape associated with the data.
     * @param id The identifier for the data.
     * @throws UnsupportedOperationException if called directly.
     */
    @Override
    public void insertData(NodeData data, final IShape shape, int id) {
        throw new UnsupportedOperationException("This method is not supported. Use insertData with document parameter instead.");
    }

    /**
     * Inserts data into the CDIRTree at the specified region and ID.
     * This method is not supported in this implementation. Use the version with document parameter instead.
     *
     * @param datum The NodeData to insert.
     * @param region The region associated with the data.
     * @param id The identifier for the data.
     * @throws UnsupportedOperationException if called directly.
     */
    @Override
    protected void insertDataImpl(NodeData datum, Region region, int id) {
        throw new UnsupportedOperationException("This method is not supported. Use the version with document parameter instead.");
    }

    /**
     * Inserts data into the CDIRTree at the specified shape and ID, along with a set of document IDs.
     * This method ensures that the shape's dimension matches the tree's dimension before proceeding with insertion.
     *
     * @param data The NodeData to insert.
     * @param shape The shape associated with the data.
     * @param id The identifier for the data.
     * @param doc A set of document IDs associated with the data.
     * @throws IllegalArgumentException if the shape's dimension does not match the tree's dimension.
     */
    @Override
    public void insertData(final NodeData data, final IShape shape, int id, HashSet<Integer> doc) {
        if (shape.getDimension() != dimension)
            throw new IllegalArgumentException("insertData: Shape has the wrong number of dimensions.");

        Region mbr = shape.getMBR();
        insertDataImpl(data, mbr, id, doc);
    }

    /**
     * Inserts data into the CDIRTree at the specified region and ID, along with a set of document IDs.
     * This method ensures that the region's dimension matches the tree's dimension before proceeding with insertion.
     *
     * @param data The NodeData to insert.
     * @param mbr The region associated with the data.
     * @param id The identifier for the data.
     * @param doc A set of document IDs associated with the data.
     * @throws IllegalArgumentException if the region's dimension does not match the tree's dimension.
     */
    @Override
    protected void insertDataImpl(NodeData data, Region mbr, int id, HashSet<Integer> doc) {
        // Verify that the region dimension matches the tree dimension
        assert mbr.getDimension() == dimension;

        // Initialize path tracking and overflow handling structures
        Stack<Integer> pathBuffer = new Stack<>();

        // Read the root node
        BaseNode root = readNode(rootID);

        // Initialize overflow tracking for each level in the tree
        boolean[] overflowTable = new boolean[root.getLevel()];
        for (int level = 0; level < root.getLevel(); level++) {
            overflowTable[level] = false;
        }

        // Find the appropriate leaf node for insertion based on the MBR and documents
        BaseNode leaf = root.chooseSubtree(mbr, 0, pathBuffer, doc);

        // Insert the data into the chosen leaf node
        leaf.insertData(data, mbr, id, pathBuffer, overflowTable, doc);

        // Update statistics to reflect the inserted data
        stats.incrementData();
    }


    /**
     * Creates a CDIRTree structure based on the provided cluster tree, document store, and inverted file.
     * This method initializes and populates the CDIRTree by traversing the spatial index structure
     * and creating pseudo-documents for each node based on the cluster information.
     *
     * @param clusterTree    The mapping of document IDs to their respective cluster IDs (must not be null)
     * @param documentStore  The data store containing document weight information (must not be null)
     * @param invertedFile   The inverted file index for managing document retrieval (must not be null)
     * @return              A list of cluster-based pseudo-documents, where each inner list
     *                      contains WeightEntry objects for a specific cluster
     * @throws IllegalArgumentException if any parameter is null
     */
    public ArrayList<ArrayList<WeightEntry>> createCDIRTree(HashMap<Integer, Integer> clusterTree,
                                                            AbstractDocumentStore documentStore, IDocumentIndex invertedFile) {
        if (clusterTree == null || documentStore == null || invertedFile == null) {
            logger.error("Cluster tree, data store or inverted file is null");
            throw new IllegalArgumentException("All parameters must be non-null");
        }

        logger.debug("Creating CDIRTree structure with root ID: {}", rootID);
        // Read the root node to start the traversal process
        BaseNode rootNode = readNode(rootID);
        if (rootNode == null) {
            logger.error("Failed to read root node with ID: {}", rootID);
            throw new IllegalStateException("Root node could not be retrieved");
        }
        return cdirTraversal(clusterTree, documentStore, invertedFile, rootNode);
    }


    /**
     * Traverses the CDIRTree recursively to build the structure and populate the inverted file with documents.
     * This method processes each node, creating appropriate document entries based on whether the node is a leaf (level 0)
     * or an internal node. It collects documents from the document store and adds them to the inverted file.
     *
     * @param clusterTree    The mapping of document IDs to their respective cluster IDs
     * @param documentStore  The data store containing document weight information
     * @param invertedFile   The inverted file index for managing document retrieval
     * @param node           The current node being processed in the traversal
     * @return               A list of cluster-based pseudo-documents
     */
    private ArrayList<ArrayList<WeightEntry>> cdirTraversal(HashMap<Integer, Integer> clusterTree, AbstractDocumentStore documentStore, IDocumentIndex invertedFile, BaseNode node) {
        // Create the inverted file entry for the current node
        invertedFile.create(node.getIdentifier());

        if (node.getLevel() == 0) {
            // Process leaf node
            logger.debug("Processing leaf node: {}", node.getIdentifier());

            for (int child = 0; child < node.getChildrenCount(); child++) {
                int docID = node.getChildIdentifier(child);

                // Retrieve document weights
                ArrayList<WeightEntry> document = documentStore.read(docID).weights;
                if (document == null) {
                    logger.error("Couldn't find document with ID: {} (document is null)", docID);
                    throw new IllegalStateException("Document retrieval failed for ID: " + docID);
                }

                // Find the cluster for this document
                Integer cluster = clusterTree.get(docID);
                if (cluster == null) {
                    logger.error("Couldn't find cluster for document ID: {}", docID);
                    throw new IllegalStateException("Missing cluster information for document ID: " + docID);
                }

                logger.debug("Adding document: nodeID={}, docID={}, cluster={}", node.getIdentifier(), docID, cluster);
                invertedFile.addDocument(node.getIdentifier(), docID, document, cluster);
            }
        } else {
            // Process internal node
            logger.debug("Processing internal node: {}", node.getIdentifier());

            for (int child = 0; child < node.getChildrenCount(); child++) {
                int childID = node.getChildIdentifier(child);
                BaseNode childNode = readNode(childID);

                // Recursively process child node
                ArrayList<ArrayList<WeightEntry>> pseudoDoc = cdirTraversal(clusterTree, documentStore, invertedFile, childNode);

                if (pseudoDoc == null) {
                    logger.error("No pseudo-documents returned for child node: {}", childID);
                    throw new IllegalStateException("Traversal failed for child node: " + childID);
                }

                // Process each cluster's pseudo-document
                for (int clusterIndex = 0; clusterIndex < pseudoDoc.size(); clusterIndex++) {
                    if (pseudoDoc.get(clusterIndex).isEmpty()) {
                        continue;
                    }

                    invertedFile.addDocument(node.getIdentifier(), childID, pseudoDoc.get(clusterIndex), clusterIndex);
                    logger.debug("Adding inner document: nodeID={}, childID={}, cluster={}", node.getIdentifier(), childID, clusterIndex);
                }
            }
        }

        // Generate and return pseudo-documents for the current node
        //return invertedFile.storeClusterEnhance(node.getIdentifier(), numberOfClusters);
        return invertedFile.storeClusterEnhance(node.getIdentifier());
    }
}

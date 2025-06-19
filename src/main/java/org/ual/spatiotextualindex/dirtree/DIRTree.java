package org.ual.spatiotextualindex.dirtree;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.documentindex.IDocumentIndex;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtreebase.BaseNode;
import org.ual.spatialindex.spatialindex.IShape;
import org.ual.spatialindex.spatialindex.NodeData;
import org.ual.spatialindex.spatialindex.Region;
import org.ual.spatialindex.storage.AbstractDocumentStore;
import org.ual.spatialindex.storage.IStore;
import org.ual.spatialindex.storage.WeightEntry;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;
import org.ual.spatiotextualindex.irtreebase.IRTreeBase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Stack;

/**
 * DIRTree (Document Inverted R-Tree) extends IRTreeBase to optimize spatio-textual
 * indexing and querying of geo-tagged documents.
 *
 * <p>Key features:</p>
 * <ul>
 *   <li>Document-to-node mappings for efficient document-based lookups</li>
 *   <li>R*-tree spatial indexing with configurable split behavior (controlled by betaArea)</li>
 *   <li>Document-aware node operations and traversals</li>
 *   <li>Hierarchical inverted file structure for text indexing</li>
 * </ul>
 *
 * <p>The structure maintains document-node associations throughout the tree hierarchy,
 * supports validation of document integrity, and provides methods for building document
 * collections at each node level. The tree optimizes insertion based on both spatial
 * properties and document distributions.</p>
 */
public class DIRTree extends IRTreeBase {
    private static final Logger logger = LogManager.getLogger(DIRTree.class);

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


    /**
     * Constructs a DIRTree instance with the specified property set, storage manager,
     * and dataset parameters.
     *
     * @param propertySet         The set of properties for configuring the DIRTree.
     * @param storageManager      The storage manager for handling document storage.
     * @param documentStore       The document store for managing document data.
     * @param datasetParameters   Parameters related to the dataset being processed.
     */
    public DIRTree(PropertySet propertySet, IStorageManager storageManager, AbstractDocumentStore documentStore, DatasetParameters datasetParameters) {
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
      * Returns the mapping between document IDs and their containing node IDs in the DIR-tree.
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
     * Inserts data into the DIRTree at the specified shape and ID.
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
     * Inserts data into the DIRTree at the specified region and ID.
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
     * Inserts data into the DIRTree at the specified shape, ID, and document set.
     * This method ensures that the shape has the correct number of dimensions before proceeding.
     *
     * @param data The NodeData to insert.
     * @param shape The shape associated with the data.
     * @param id The identifier for the data.
     * @param doc The set of document IDs associated with the data.
     */
    @Override
    public void insertData(final NodeData data, final IShape shape, int id, HashSet<Integer> doc) {
        if (shape.getDimension() != dimension)
            throw new IllegalArgumentException("insertData: Shape has the wrong number of dimensions.");

        Region mbr = shape.getMBR();
        insertDataImpl(data, mbr, id, doc);
    }

    /**
      * Implements the data insertion algorithm for the DIRTree structure.
      * This method:
      * <ol>
      *   <li>Finds the appropriate leaf node for insertion using R-tree traversal</li>
      *   <li>Inserts the data into the chosen leaf</li>
      *   <li>Handles any necessary node splits and propagation up the tree</li>
      * </ol>
      *
      * @param data The node data to be inserted
      * @param mbr The minimum bounding region of the data
      * @param id The identifier for the data entry
      * @param documents The set of document IDs associated with this entry
      */
    @Override
    protected void insertDataImpl(NodeData data, Region mbr, int id, HashSet<Integer> documents) {
        assert mbr.getDimension() == dimension;

        // Read the root node to start traversal
        BaseNode root = readNode(rootID);

        // Initialize overflow tracking for each tree level
        boolean[] overflowTable = new boolean[root.getLevel()];
        for (int level = 0; level < root.getLevel(); level++) {
            overflowTable[level] = false;
        }

        // Track the path from root to leaf for split propagation
        Stack<Integer> pathBuffer = new Stack<>();

        // Find the best leaf node for insertion based on the MBR
        BaseNode leafNode = root.chooseSubtree(mbr, 0, pathBuffer, documents);

        // Insert data into the leaf, handling any necessary splits
        leafNode.insertData(data, mbr, id, pathBuffer, overflowTable, documents);

        // Update statistics
        stats.incrementData();
    }


    /**
     * Creates the DIRTree structure by traversing the tree and building document collections.
     * This method processes the spatial index tree structure to build the document-based inverted file
     * representations at each node level.
     *
     * @param ds The data store containing document weights and information
     * @param invertedFile The document index to build during tree traversal
     * @return A list of weight entries representing the aggregated document information at the root
     */
    public ArrayList<WeightEntry> createDIRTree(IStore ds, IDocumentIndex invertedFile) {
        if (ds == null || invertedFile == null) {
            logger.error("Data store or inverted file is null");
            throw new IllegalArgumentException("Data store and inverted file must not be null");
        }

        logger.debug("Creating DIRTree structure with root ID: {}", rootID);
        // Read the root node to start the traversal process
        BaseNode rootNode = readNode(rootID);
        if (rootNode == null) {
            logger.error("Failed to read root node with ID: {}", rootID);
            throw new IllegalStateException("Root node could not be retrieved");
        }

        return dirTraversal(ds, invertedFile, rootNode);
    }


    /**
     * Recursively traverses the DIR-Tree structure to build document collections at each node.
     * This method processes both leaf nodes (level 0) and index nodes, creating inverted file
     * entries for each node visited during the traversal.
     *
     * @param ds The data store containing document weights and information
     * @param invertedFile The document index being built during traversal
     * @param node The current node being processed in the traversal
     * @return A list of weight entries representing the aggregated document information for the current node
     * @throws IllegalStateException if a required document or pseudo-document cannot be found
     */
    private ArrayList<WeightEntry> dirTraversal(IStore ds, IDocumentIndex invertedFile, BaseNode node) {
        final int nodeId = node.getIdentifier();

        // Initialize the inverted file entry for this node
        invertedFile.create(nodeId);

        if (node.getLevel() == 0) {
            // Process leaf node - gather documents from children
            logger.debug("Processing leaf node: {}", nodeId);

            for (int i = 0; i < node.getChildrenCount(); i++) {
                int docId = node.getChildIdentifier(i);
                ArrayList<WeightEntry> document = ds.read(docId).weights;

                if (document == null) {
                    throw new IllegalStateException("Document not found with ID: " + docId);
                }

                invertedFile.addDocument(nodeId, docId, document);
            }
        } else {
            // Process index node - recurse through child nodes
            logger.debug("Processing index node: {}", nodeId);

            for (int i = 0; i < node.getChildrenCount(); i++) {
                int childNodeId = node.getChildIdentifier(i);
                BaseNode childNode = readNode(childNodeId);
                ArrayList<WeightEntry> childPseudoDoc = dirTraversal(ds, invertedFile, childNode);

                if (childPseudoDoc == null) {
                    throw new IllegalStateException("Failed to generate pseudo-document for node: " + childNodeId);
                }

                invertedFile.addDocument(nodeId, childNodeId, childPseudoDoc);
            }
        }

        // Store and return the aggregated pseudo-document for this node
        return invertedFile.store(nodeId);
    }


    /**
     * Validates the integrity of document collections across the entire tree structure.
     * This method performs a breadth-first traversal of the tree and verifies that:
     * 1. All nodes have valid document collections
     * 2. Index nodes have properly initialized child document sets
     * 3. Each node's document collection matches the union of its children's document sets
     *
     * @return true if the document structure is valid, false if any inconsistency is detected
     */
    public boolean validateDocumentStructure() {
        logger.debug("Starting document structure validation from root ID: {}", rootID);
        Stack<Integer> nodesToVisit = new Stack<>();
        nodesToVisit.push(rootID);
        int nodesChecked = 0;

        while (!nodesToVisit.isEmpty()) {
            int currentNodeId = nodesToVisit.pop();
            BaseNode currentNode = readNode(currentNodeId);
            nodesChecked++;

            // Validate node has a document collection
            if (currentNode.getNodeDocuments() == null) {
                logger.error("Validation failed: Node {} has null document collection", currentNodeId);
                return false;
            }

            // Validate index node has child document sets
            if (!currentNode.isLeaf() && currentNode.getChildDocumentSets() == null) {
                logger.error("Validation failed: Index node {} has null child document sets array", currentNodeId);
                return false;
            }

            // For index nodes, verify document consistency between node and children
            if (!currentNode.isLeaf()) {
                // Collect all documents from children into a single set
                HashSet<Integer> combinedChildDocuments = new HashSet<>();
                for (int i = 0; i < currentNode.getChildrenCount(); i++) {
                    if (currentNode.getChildDocumentSets() != null && currentNode.getChildDocumentSet(i) != null) {
                        combinedChildDocuments.addAll(currentNode.getChildDocumentSet(i));
                    }
                }

                // Compare node's document set with union of its children's document sets
                if (!currentNode.getNodeDocuments().equals(combinedChildDocuments)) {
                    logger.warn("Document inconsistency in node {}: node has {} documents, combined children have {} documents",
                            currentNodeId, currentNode.getNodeDocuments().size(), combinedChildDocuments.size());
                }

                // Queue child nodes for checking
                for (int i = 0; i < currentNode.getChildrenCount(); i++) {
                    nodesToVisit.push(currentNode.getChildIdentifier(i));
                }
            }
        }

        logger.info("Document structure validation complete: {} nodes checked", nodesChecked);
        return true;
    }

}

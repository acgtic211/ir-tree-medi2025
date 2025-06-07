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

public class DIRTree extends IRTreeBase {
    private static final Logger logger = LogManager.getLogger(DIRTree.class);

    // Enhance R*-Tree variables
    /** Factor used in R*-tree optimization for area-based node splitting decisions */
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


    public DIRTree(PropertySet propertySet, IStorageManager storageManager, AbstractDocumentStore documentStore, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);
        setDocumentAware(true);
        this.documentStore = documentStore;
        this.documentNodeMapping = new HashMap<>();

        setBetaArea(getFloatProperty(propertySet, "BetaArea", i -> i < 1.0f || i > 0.0f,
                "Property Dimension must be in (0.0, 1.0)"));
    }

    @Override
    public float getBetaArea() {
        return betaArea;
    }

    @Override
    public void setBetaArea(float beta) {
        if (beta < 0.0f || beta > 1.0f) {
            throw new IllegalArgumentException("Beta must be between 0 and 1");
        }
        betaArea = beta;
    }

    @Override
    public AbstractDocumentStore getDocumentStore() {
        return documentStore;
    }

    @Override
    public HashMap<Integer, HashSet<Integer>> getDocumentNodeMapping() {
        return documentNodeMapping;
    }

    @Override
    public void insertData(NodeData data, final IShape shape, int id) {
        throw new UnsupportedOperationException("This method is not supported. Use insertData with document parameter instead.");
    }

    @Override
    protected void insertDataImpl(NodeData datum, Region region, int id) {
        throw new UnsupportedOperationException("This method is not supported. Use the version with document parameter instead.");
    }

    @Override
    public void insertData(final NodeData data, final IShape shape, int id, HashSet<Integer> doc) {
        if (shape.getDimension() != dimension)
            throw new IllegalArgumentException("insertData: Shape has the wrong number of dimensions.");

        Region mbr = shape.getMBR();
        insertDataImpl(data, mbr, id, doc);
    }

    @Override
    protected void insertDataImpl(NodeData data, Region mbr, int id, HashSet<Integer> doc) {
        assert mbr.getDimension() == dimension;

        boolean[] overflowTable;

        Stack<Integer> pathBuffer = new Stack<>();

        BaseNode root = readNode(rootID);

        overflowTable = new boolean[root.getLevel()];
        for (int level = 0; level < root.getLevel(); level++)
            overflowTable[level] = false;

        BaseNode leaf = root.chooseSubtree(mbr, 0, pathBuffer, doc);
        leaf.insertData(data, mbr, id, pathBuffer, overflowTable, doc);

        stats.incrementData();
    }


    public ArrayList<WeightEntry> createDIRTree(IStore ds, IDocumentIndex invertedFile) {
        // Implementation for creating the DIRTree
        // This method should initialize the DIRTree structure and set up any necessary parameters
        // based on the provided dataset and inverted file.
        BaseNode node = readNode(rootID);

        return dirTraversal(ds, invertedFile, node);
    }

    private ArrayList<WeightEntry> dirTraversal(IStore ds, IDocumentIndex invertedFile, BaseNode node) {
        if (node.getLevel() == 0) {
            invertedFile.create(node.getIdentifier());

            int child;
            for (child = 0; child < node.getChildrenCount(); child++) {
                int docID = node.getChildIdentifier(child);

                ArrayList<WeightEntry> document = ds.read(docID).weights;
                if (document == null) {
                    logger.error("Can't find document: {}", docID);
                    System.exit(-1);
                }
                invertedFile.addDocument(node.getIdentifier(), docID, document);
            }

            ArrayList<WeightEntry> pseudoDoc = invertedFile.store(node.getIdentifier());

            return pseudoDoc;

        } else {
            invertedFile.create(node.getIdentifier());
            logger.debug("Processing index node: {}", node.getIdentifier());

            int child;
            for (child = 0; child < node.getChildrenCount(); child++) {
                BaseNode nn = readNode(node.getChildIdentifier(child));
                ArrayList<WeightEntry> pseudoDoc = dirTraversal(ds, invertedFile, nn);
                int docID = node.getChildIdentifier(child);

                if (pseudoDoc == null) {
                    logger.error("Can't find document: {}", docID);
                    System.exit(-1);
                }

                invertedFile.addDocument(node.getIdentifier(), docID, pseudoDoc);
            }

            ArrayList<WeightEntry> pseudoDoc = invertedFile.store(node.getIdentifier());

            return pseudoDoc;
        }
    }


    //TODO TESTING METHOD
    /**
     * Validates document collections across all tree nodes
     * @return true if all document collections are valid
     */
    public boolean validateDocumentStructure() {
        Stack<Integer> stack = new Stack<>();
        stack.push(rootID);

        while (!stack.isEmpty()) {
            int nodeId = stack.pop();
            BaseNode node = readNode(nodeId);

            // Check that document collection exists
            if (node.getNodeDocuments() == null) {
                logger.error("Node {} has null document collection", nodeId);
                return false;
            }

            // Check docList array
            if (!node.isLeaf() && node.getChildDocumentSets() == null) {
                logger.error("Index node {} has null docList array", nodeId);
                return false;
            }

            // Verify document consistency
            HashSet<Integer> aggregatedDocs = new HashSet<>();
            for (int i = 0; i < node.getChildrenCount(); i++) {
                if (node.getChildDocumentSets() != null && node.getChildDocumentSet(i) != null) {
                    aggregatedDocs.addAll(node.getChildDocumentSet(i));
                }
            }

            if (!node.getNodeDocuments().equals(aggregatedDocs)) {
                logger.warn("Node {} document collection inconsistency: {} vs {}",
                        nodeId, node.getNodeDocuments().size(), aggregatedDocs.size());
            }

            // Queue children for checking if this is an index node
            if (!node.isLeaf()) {
                for (int i = 0; i < node.getChildrenCount(); i++) {
                    stack.push(node.getChildIdentifier(i));
                }
            }
        }

        return true;
    }

}

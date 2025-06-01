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

public class CDIRTree extends IRTreeBase {
    private static final Logger logger = LogManager.getLogger(CDIRTree.class);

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
    
    
    public CDIRTree(PropertySet propertySet, IStorageManager storageManager, AbstractDocumentStore documentStore, DatasetParameters datasetParameters) {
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


    public ArrayList<ArrayList<WeightEntry>>  createCDIRTree(HashMap<Integer, Integer> clusterTree, 
                                                             AbstractDocumentStore documentStore, IDocumentIndex invertedFile) {
        BaseNode node = readNode(rootID);

        return cdirTraversal(clusterTree, documentStore, invertedFile, node);
    }

    private ArrayList<ArrayList<WeightEntry>> cdirTraversal(HashMap<Integer, Integer> clusterTree, AbstractDocumentStore documentStore, IDocumentIndex invertedFile, BaseNode node) {
        if (node.getLevel() == 0) {
            invertedFile.create(node.getIdentifier());

            int child;
            for (child = 0; child < node.getChildrenCount(); child++) {
                int docID = node.getChildIdentifier(child);

                ArrayList<WeightEntry> document = documentStore.read(docID).weights;
                if (document == null) {
                    logger.error("Couldn't find document: {} (document == null)", docID);
                    System.exit(-1);
                }

                Integer var = clusterTree.get(docID);
                if (var == null) {
                    logger.error("Couldn't find cluster: {} (var == null)", docID);
                    System.exit(-1);
                }
                int cluster = var;
                logger.debug("Adding DOC: nodeID: {} docID: {} DOC: {} Cluster: {}", node.getIdentifier(), docID, document, cluster);
                invertedFile.addDocument(node.getIdentifier(), docID, document, cluster);
            }
            //ArrayList<ArrayList<WeightEntry>> pseudoDoc = invertedFile.storeClusterEnhanceDIRTree(node.getIdentifier());
            ArrayList<ArrayList<WeightEntry>> pseudoDoc = invertedFile.storeClusterEnhance(node.getIdentifier(), numberOfClusters);

            return pseudoDoc;
        } else {
            invertedFile.create(node.getIdentifier());
            logger.debug("processing index node: {}", node.getIdentifier());

            int child;
            for (child = 0; child < node.getChildrenCount(); child++) {
                BaseNode nn = readNode(node.getChildIdentifier(child));
                ArrayList<ArrayList<WeightEntry>> pseudoDoc = cdirTraversal(clusterTree, documentStore, invertedFile, nn);
                int docID = node.getChildIdentifier(child);
                if (pseudoDoc == null) {
                    logger.error("Couldn't find document: {} (pseudoDoc == null)", docID);
                    System.exit(-1);
                }
                for (int i = 0; i < pseudoDoc.size(); i++) {
                    if (pseudoDoc.get(i).isEmpty())
                        continue;
                    invertedFile.addDocument(node.getIdentifier(), docID, pseudoDoc.get(i), i);
                    logger.debug("Adding inner DOC: nodeID: {}  docID: {}", node.getIdentifier(), docID);
                }
            }
            //ArrayList<ArrayList<WeightEntry>> pseudoDoc = invertedFile.storeClusterEnhanceDIRTree(node.getIdentifier());
            ArrayList<ArrayList<WeightEntry>> pseudoDoc = invertedFile.storeClusterEnhance(node.getIdentifier(), numberOfClusters);

            return pseudoDoc;
        }
    }
}

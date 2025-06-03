package org.ual.spatialindex.rtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.spatialindex.*;
import org.ual.spatialindex.storage.AbstractDocumentStore;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.InvalidPageException;
import org.ual.spatialindex.storagemanager.PropertySet;

import java.util.*;


/**
 * Base class for R-Tree implementations, providing common functionality and
 * structure for derived classes.
 *
 * <p>This class serves as a foundation for various R-Tree types, encapsulating
 * shared properties, methods, and behaviors. It defines the core structure of
 * the R-Tree, including node management, parameter handling, and query
 * operations.
 *
 * <p>Subclasses should implement specific R-Tree variants and provide concrete
 * implementations for abstract methods defined in this class.
 */

public abstract class BaseRTree implements ISpatialIndex {
    protected static final Logger logger = LogManager.getLogger(BaseRTree.class);
    protected int rootID;
    protected IStorageManager storageManager;
    protected DatasetParameters datasetParameters;
    protected float alphaDistribution;
    protected int numOfVisitedNodes;
    //protected int numOfClusters;
    protected int treeVariant;
    protected float fillFactor;
    protected int indexCapacity;
    protected int leafCapacity;
    protected int nearMinimumOverlapFactor;
    // The R*-Tree 'p' constant, for calculating nearly minimum overlap cost.
    // [Beckmann, Kriegel, Schneider, Seeger 'The R*-tree: An efficient and
    // Robust Access Method
    // for Points and Rectangles, Section 4.1]

    protected float splitDistributionFactor;
    // The R*-Tree 'm' constant, for calculating spliting distributions.
    // [Beckmann, Kriegel, Schneider, Seeger 'The R*-tree: An efficient and
    // Robust Access Method
    // for Points and Rectangles, Section 4.2]

    protected float reinsertFactor;
    // The R*-Tree 'p' constant, for removing entries at reinserts.
    // [Beckmann, Kriegel, Schneider, Seeger 'The R*-tree: An efficient and
    // Robust Access Method
    // for Points and Rectangles, Section 4.3]

    protected int dimension;
    protected Region infiniteRegion;
    protected BaseStatistics stats;

    // Document aware R-Tree variables
    // Flag to indicate document-aware features
    protected boolean documentAwareEnabled = false;
//    protected static double betaArea;
//    protected HashMap<Integer, HashSet<Integer>> docTree;
//    protected AbstractDocumentStore objstore;

    protected final Map<String, Object> defaultValues = new HashMap<>();


    /**
     * Checks if document-aware features are enabled for this R-Tree.
     * @return true if document-aware features are enabled, false otherwise.
     */
    public boolean isDocumentAware() {
        return documentAwareEnabled;
    }

    /**
     * Sets the document-aware flag for this R-Tree.
     * @param documentAwareEnabled true to enable document-aware features, false to disable.
     */
    public void setDocumentAware(boolean documentAwareEnabled) {
        this.documentAwareEnabled = documentAwareEnabled;
    }

    /**
     * Gets the betaArea parameter, used in document-aware splitting.
     * Subclasses that are document-aware should override this.
     * @return The betaArea value.
     * @throws UnsupportedOperationException if the R-Tree is not document-aware.
     */
    public float getBetaArea() {
        if (!isDocumentAware()) {
            throw new UnsupportedOperationException("getBetaArea() is not supported by this R-Tree type.");
        }
        // Document-aware subclasses (e.g., DIRTree) should override this
        // to return their specific betaArea value.
        return 0.0f; // Or throw, or make abstract
    }

    public void setAlphaDistribution(float alphaDistribution) {
        this.alphaDistribution = alphaDistribution;
    }

    public float getAlphaDistribution() {
        return alphaDistribution;
    }

    /**
     * Sets the betaArea parameter, used in document-aware splitting.
     * Subclasses that are document-aware should override this.
     * @param betaArea The betaArea value to set.
     * @throws UnsupportedOperationException if the R-Tree is not document-aware.
     */
    public void setBetaArea(float betaArea) {
        if (!isDocumentAware()) {
            throw new UnsupportedOperationException("setBetaArea() is not supported by this R-Tree type.");
        }
        // Document-aware subclasses (e.g., DIRTree) should override this
        // to set their specific betaArea value.
    }

    /**
     * Gets the AbstractDocumentStore instance, used in document-aware trees.
     * Subclasses that are document-aware should override this.
     * @return The AbstractDocumentStore instance.
     * @throws UnsupportedOperationException if the R-Tree is not document-aware.
     */
    public AbstractDocumentStore getDocumentStore() {
        if (!isDocumentAware()) {
            throw new UnsupportedOperationException("getObjectStore() is not supported by this R-Tree type.");
        }
        // Document-aware subclasses (e.g., DIRTree) should override this
        // to return their specific objstore instance.
        return null; // Or throw, or make abstract
    }

    /**
     * Gets the document-node mapping, used in document-aware trees.
     * Subclasses that are document-aware should override this.
     * @return The document-node mapping.
     * @throws UnsupportedOperationException if the R-Tree is not document-aware.
     */
    public HashMap<Integer, HashSet<Integer>> getDocumentNodeMapping() {
        if (!isDocumentAware()) {
            throw new UnsupportedOperationException("getDocumentNodeMapping() is not supported by this R-Tree type.");
        }
        // Document-aware subclasses (e.g., DIRTree) should override this
        // to return their specific docTree instance.
        return null; // Or throw, or make abstract
    }

    // TODO TEST METHODS
    public INode getRoot() {
        return readNode(rootID);
    }


    public int getHeight() {
        return stats.treeHeight;
    }

    public void setDataCount(int totalEntries) {
        stats.data = totalEntries;
    }

    public void addNodeCountForLevel(int i) {
        stats.nodesInLevel.add(i);
    }

    public void setTreeHeight(int level) {
        stats.treeHeight = level;
    }

    public int getDimension() {
        return dimension;
    }

    public Region getInfiniteRegion() {
        return infiniteRegion;
    }

    public void setRootIdentifier(int identifier) {
        rootID = identifier;
    }

    public double getFillFactor() {
        return fillFactor;
    }

    public int getTreeVariant() {
        return treeVariant;
    }

    public int getLeafCapacity() {
        return leafCapacity;
    }

    public enum parameter {
        indexCapacity,
        leafCapacity,
        fillFactor,
        nearMinimumOverlapFactor,
        splitDistributionFactor,
        reinsertFactor,
        dimension,
        treeVariant
    }






    // TODO TEST METHODS DELETE
    public String printTree() {
        StringBuilder sb = new StringBuilder();
        Stack<BaseNode> st = new Stack<>();
        BaseNode root = readNode(rootID);

        st.push(root);

        while (!st.empty()) {
            BaseNode n = st.pop();

            if (n.level == 0) {
                sb.append("Leaf: ");
                sb.append(n.printNode());
                sb.append("\n");
            } else {
                sb.append("Index: ");
                sb.append(n.printNode());
                sb.append("\n");

                for (int child = 0; child < n.children; child++) {
                    st.push(readNode(n.identifiers[child]));
                }
            }
        }

        return sb.toString();
    }
    public Integer getRootIdentifier() {
        return rootID;
    }




    // ===================================
    //          CONSTRUCTOR METHODS
    // ===================================

    public BaseRTree(IStorageManager storageManager, DatasetParameters datasetParameters) {
        this.storageManager = storageManager;
        this.datasetParameters = datasetParameters;
    }

    // ===================================
    //          ABSTRACT METHODS
    // ===================================

    /**
     * Loads parameters from a property set into the R-tree.
     *
     * @param propertySet The property set containing R-tree parameters
     */
    protected abstract void loadParameters(PropertySet propertySet);

    /**
     * Inserts data into the R-tree.
     *
     * @param data The node data to insert
     * @param shape The spatial shape of the data
     * @param id The identifier for the data
     */
    public abstract void insertData(NodeData data, final IShape shape, int id);

    /**
     * Implementation of data insertion logic.
     *
     * @param datum The data to insert
     * @param region The region for the data
     * @param id The identifier
     * @param level The level in the tree
     * @param overflowTable Table tracking node overflows
     */
    protected abstract void insertDataImpl(NodeData datum, Region region, int id, int level, boolean[] overflowTable);

    // TODO TEMPORARY
    public abstract void insertData(NodeData data, final IShape shape, int id, HashSet<Integer> doc);
    // TODO TEMPORARY
    protected abstract void insertDataImpl(NodeData data, Region mbr, int id, HashSet<Integer> doc);

    /**
     * Deletes data from the R-tree.
     *
     * @param shape The shape of the data to delete
     * @param id The identifier of the data to delete
     * @return true if deletion was successful, false otherwise
     */
    public abstract boolean deleteData(final IShape shape, int id);


    // ===================================
    //          CONSTRUCTOR METHODS
    // ===================================

    /**
      * Returns the configuration properties of the R-tree index as a PropertySet object.
      * This includes parameters such as:
      * - Dimension: Number of spatial dimensions
      * - IndexCapacity: Maximum number of entries in index nodes
      * - LeafCapacity: Maximum number of entries in leaf nodes
      * - TreeVariant: Type of R-tree variant being used
      * - FillFactor: Minimum node fill factor (between 0 and 1)
      * - NearMinimumOverlapFactor: Factor used in R*-tree variant for minimizing overlap
      * - SplitDistributionFactor: Factor used for node splitting distribution
      * - ReinsertFactor: Factor used for forced reinsertions
      *
      * @return A PropertySet containing all the R-tree's configuration parameters
      * @see PropertySet
      */
    public PropertySet getIndexProperties() {
        PropertySet properties = new PropertySet();

        // Add all R-tree parameters to the property set
        properties.setProperty("Dimension", dimension);
        properties.setProperty("IndexCapacity", indexCapacity);
        properties.setProperty("LeafCapacity", leafCapacity);
        properties.setProperty("TreeVariant", treeVariant);
        properties.setProperty("FillFactor", fillFactor);
        properties.setProperty("NearMinimumOverlapFactor", nearMinimumOverlapFactor);
        properties.setProperty("SplitDistributionFactor", splitDistributionFactor);
        properties.setProperty("ReinsertFactor", reinsertFactor);

        return properties;
    }

    /**
      * Validates the structural integrity of the R-tree index by performing
      * comprehensive checks on its hierarchical organization.
      *
      * The validation process includes:
      * 1. Root Level Verification:
      *    - Ensures the root node's level matches the tree height
      *    - Verifies the root exists and is properly initialized
      *
      * 2. MBR Consistency:
      *    - Verifies each node's MBR is correctly derived from its children
      *    - Ensures MBRs are properly contained within their parent's MBR
      *
      * 3. Parent-Child Relationship:
      *    - Validates that parent node MBRs accurately encompass their children
      *    - Checks for proper hierarchical relationships between levels
      *
      * 4. Statistics Verification:
      *    - Confirms node count per level matches maintained statistics
      *    - Validates the total node count across all levels
      *
      * @return true if all validation checks pass, false if any inconsistency is detected
      */
    public boolean isIndexValid() {
        boolean isValid = true;
        Stack<ValidateEntry> entryStack = new Stack<>();
        BaseNode root = readNode(rootID);

        if (root.level != stats.treeHeight - 1) {
            logger.error("Invalid root level");
            return false;
        }

        Map<Integer, Integer> nodesInLevel = new HashMap<>();
        nodesInLevel.put(root.level, 1);

        entryStack.push(new ValidateEntry(root.nodeMBR, root));

        while (!entryStack.isEmpty()) {
            ValidateEntry validateEntry = entryStack.pop();
            BaseNode node = validateEntry.node;

            // Calculate the actual MBR from child nodes
            Region calculatedMBR = calculateNodeMBR(node);

            // Check if actual MBR equals node's stored MBR
            if (!calculatedMBR.equals(node.nodeMBR)) {
                logger.error("Invalid node MBR information for node {}", node.identifier);
                isValid = false;
            }
            // Check if parent MBR correctly represents this node
            else if (!calculatedMBR.equals(validateEntry.parentMBR)) {
                logger.error("Invalid parent MBR information for node {}", node.identifier);
                isValid = false;
            }

            // If not a leaf node, add children to stack for verification
            if (node.level > 0) {
                for (int child = 0; child < node.children; child++) {
                    BaseNode childNode = readNode(node.identifiers[child]);
                    nodesInLevel.merge(childNode.level, 1, Integer::sum);
                    entryStack.push(new ValidateEntry(node.mbr[child], childNode));
                }
            }
        }

        // Verify node count statistics
        int totalNodes = 0;
        for (int level = 0; level < stats.treeHeight; level++) {
            int nodesInCurrentLevel = nodesInLevel.getOrDefault(level, 0);
            int expectedNodesInLevel = stats.nodesInLevel.get(level);
            if (nodesInCurrentLevel != expectedNodesInLevel) {
                logger.error("Invalid number of nodes in level {}: found {}, expected {}",
                    level, nodesInCurrentLevel, expectedNodesInLevel);
                isValid = false;
            }
            totalNodes += expectedNodesInLevel;
        }

        if (totalNodes != stats.nodes) {
            logger.error("Invalid number of nodes: expected {}, found {} in tree",
                stats.nodes, totalNodes);
            isValid = false;
        }

        return isValid;
    }

    /**
     * Calculates the minimum bounding rectangle for a node based on its children.
     *
     * @param node The node to calculate the MBR for
     * @return The calculated MBR
     */
    private Region calculateNodeMBR(BaseNode node) {
        Region calculatedMBR = infiniteRegion.clone();

        for (int dim = 0; dim < dimension; dim++) {
            calculatedMBR.low[dim] = Double.POSITIVE_INFINITY;
            calculatedMBR.high[dim] = Double.NEGATIVE_INFINITY;

            for (int child = 0; child < node.children; child++) {
                calculatedMBR.low[dim] = Math.min(calculatedMBR.low[dim], node.mbr[child].low[dim]);
                calculatedMBR.high[dim] = Math.max(calculatedMBR.high[dim], node.mbr[child].high[dim]);
            }
        }

        return calculatedMBR;
    }

    /**
       * Reads a node from the storage manager and creates a concrete node instance based on its type.
       * This method acts as a factory method that constructs either an index node or a leaf node
       * depending on the stored node type in the storage manager.
       *
       * <p>The method performs the following operations:
       * <ol>
       *   <li>Loads the raw node data from the storage manager using the provided ID
       *   <li>Determines the node type (index or leaf) from the loaded data
       *   <li>Creates the appropriate concrete node instance
       *   <li>Initializes the node with the loaded data
       *   <li>Updates the tree's read statistics
       * </ol>
       *
       * @param id The unique identifier of the node to read from storage
       * @return A fully initialized {@link BaseNode} instance, either a
       *         {@link BaseIndex} for internal nodes or {@link BaseLeaf} for leaf nodes
       * @throws IllegalStateException if the node data cannot be read from storage or if
       *         the stored node type is invalid
       * @see IStorageManager#loadNode(int)
       * @see SpatialIndex#PersistentIndex
       * @see SpatialIndex#PersistentLeaf
       */
    public BaseNode readNode(int id) {
        try {
            // Load node data from storage manager
            BaseNode nodeData = (BaseNode) storageManager.loadNode(id);
            int nodeType = nodeData.getNodeType();

            // Create the appropriate node type based on the stored node type
            BaseNode node;
            switch (nodeType) {
                case SpatialIndex.PersistentIndex:
                    node = new BaseIndex(this, id, 0);
                    break;
                case SpatialIndex.PersistentLeaf:
                    node = new BaseLeaf(this, id);
                    break;
                default:
                    throw new IllegalStateException("Invalid node type " + nodeType + " encountered when reading node " + id);
            }

            // Load data into the node and update statistics
            node.load(nodeData);
            stats.incrementReads();
            return node;

        } catch (InvalidPageException e) {
            logger.error("Failed to read node with ID {}: {}", id, e.getMessage());
            throw new IllegalStateException("Failed to read node with ID " + id, e);
        }

        //TODO ORIGINAL

//        BaseNode nodeData;
//
//        int nodeType = -1;
//        BaseNode n = null;
//
//        try {
//            nodeData = (BaseNode) storageManager.loadNode(id);
//            nodeType = nodeData.nodeType;
//
//            if (nodeType == SpatialIndex.PersistentIndex)
//                n = new BaseIndex(this, -1, 0);
//            else if (nodeType == SpatialIndex.PersistentLeaf)
//                n = new BaseLeaf(this, -1);
//            else
//                throw new IllegalStateException("readNode failed reading the correct node type information");
//
//            n.rTree = this;
//            n.identifier = id;
//            n.load(nodeData);
//
//            stats.reads++;
//        } catch (InvalidPageException e) {
//            logger.error(e);
//            throw new IllegalStateException("readNode failed with InvalidPageException");
//        }
//
//
//        return n;

    }

    /**
      * Writes a node to the storage manager and updates relevant tree statistics.
      * If the node has a negative identifier, it is treated as a new node and assigned
      * a new page ID. Otherwise, the existing page is updated with the node's current state.
      *
      * @param node The node to write to storage. Must not be null.
      * @return The page ID where the node was stored. For new nodes, this will be a newly
      *         allocated page ID. For existing nodes, this will be the same as their current identifier.
      * @throws IllegalStateException if the storage operation fails due to an {@link InvalidPageException}
      * @see IStorageManager#storeNode(int, INode)
      * @see BaseNode#store()
      */
    public int writeNode(BaseNode node) throws IllegalStateException {
        // Determine if this is a new node or an update to existing node
        int page = node.identifier < 0 ? IStorageManager.NewPage : node.identifier;
        boolean isNewNode = node.identifier < 0;

        try {
            // Store the node data and get the page ID
            page = storageManager.storeNode(page, node.store());

            // Update node identifier and statistics for new nodes
            if (isNewNode) {
                node.identifier = page;
                stats.nodes++;
                stats.nodesInLevel.set(node.level, stats.nodesInLevel.get(node.level) + 1);
            }

            stats.writes++;
            return page;
        } catch (InvalidPageException e) {
            logger.error("Failed to write node: {}", e.getMessage(), e);
            throw new IllegalStateException("writeNode failed with InvalidPageException", e);
        }



        //TODO ORIGINAL
//        BaseNode node2;
//        //NodeEntry entry = new NodeEntry();
//
//        node2 = node.store();
//        //entry.node = node;
//
//        int page;
//        if (node.identifier < 0)
//            page = IStorageManager.NewPage;
//        else
//            page = node.identifier;
//
//        try {
//            page = storageManager.storeNode(page, node2); //(page, buffer);
//        } catch (InvalidPageException e) {
//            System.err.println(e);
//            throw new IllegalStateException("writeNode failed with InvalidPageException");
//        }
//
//        if (node.identifier < 0) {
//            node.identifier = page;
//            stats.nodes++;
//            int i = stats.nodesInLevel.get(node.level);
//            stats.nodesInLevel.set(node.level, i + 1);
//        }
//
//        stats.writes++;
//
////        for (INodeCommand writeNodeCommand : writeNodeCommands) {
////            writeNodeCommand.execute(node);
////        }
//
//        return page;



    }

    /**
      * Deletes a node from the storage manager and updates the tree statistics.
      * This method performs two main operations:
      * 1. Removes the node from the underlying storage through the storage manager
      * 2. Updates the R-tree statistics by decrementing the total node count and
      *    adjusting the node count for the specific tree level
      *
      * @param node The node to be deleted from storage. Must not be null and must
      *            have a valid identifier
      * @throws IllegalStateException if the deletion operation fails due to an
      *         {@link InvalidPageException} in the storage manager
      * @see IStorageManager#deleteNode(int)
      */
    public void deleteNode(BaseNode node) {
        try {
            // Delete node from storage manager
            storageManager.deleteNode(node.identifier);

            // Update tree statistics
            stats.nodes--;
            stats.nodesInLevel.set(node.level, stats.nodesInLevel.get(node.level) - 1);
        } catch (InvalidPageException e) {
            logger.error("Failed to delete node {}: {}", node.identifier, e.getMessage(), e);
            throw new IllegalStateException("deleteNode failed with InvalidPageException", e);
        }
    }

    public IStatistics getStatistics() {
        return stats.clone();
    }

    // ==============================
    //          QUERY METHODS
    // ==============================


    /**
      * Performs a containment query on the R-tree to find all indexed shapes that are
      * completely contained within the given query shape. A shape is considered contained
      * if every point of the shape lies within the query shape's boundaries.
      *
      * @param query   The query shape used to test containment. All returned shapes
      *               must fit entirely within this shape's boundaries
      * @param visitor The visitor implementation that will process each matching entry.
      *               The visitor's visitNode() method is called for traversed nodes,
      *               and visitData() is called for matching entries
      * @throws IllegalArgumentException if the query shape's dimension does not match
      *         the R-tree's dimension ({@link #dimension})
      * @see #rangeQuery(int, IShape, IVisitor)
      * @see SpatialIndex#ContainmentQuery
      */
    public void containmentQuery(final IShape query, final IVisitor visitor) {
        if (query.getDimension() != dimension) {
            throw new IllegalArgumentException("containmentQuery: Shape has the wrong number of dimensions.");
        }
        // Delegate to the general range query with containment type
        rangeQuery(SpatialIndex.ContainmentQuery, query, visitor);
    }


    /**
      * Performs an intersection query to find all indexed shapes that intersect with the given query shape.
      * Two shapes intersect if they share at least one common point. This operation is more efficient than
      * a containment query since it only needs to verify partial overlap rather than complete containment.
      *
      * @param query   The query shape to test intersection against. Must have the same number of dimensions
      *               as the R-tree ({@link #dimension})
      * @param visitor The visitor implementation that processes matching entries. Its visitNode() method is
      *               called for each traversed node, and visitData() for each matching entry
      * @throws IllegalArgumentException if the query shape's dimension does not match the R-tree's dimension
      * @see #rangeQuery(int, IShape, IVisitor)
      * @see SpatialIndex#IntersectionQuery
      */
    public void intersectionQuery(final IShape query, final IVisitor visitor) {
        // Validate dimensions match before proceeding
        if (query.getDimension() != dimension) {
            throw new IllegalArgumentException("intersectionQuery: Shape has the wrong number of dimensions.");
        }
        // Delegate to the general range query with containment type
        rangeQuery(SpatialIndex.IntersectionQuery, query, visitor);
    }


    /**
      * Performs a point location query to find all indexed shapes that contain the given query shape.
      *
      * <p>This method supports two types of queries:
      * <ul>
      *   <li>Point queries - finds all shapes that contain the query point
      *   <li>Region queries - finds all shapes that intersect with the query region
      * </ul>
      *
      * <p>For point queries, the method finds exact matches where the query point lies within
      * indexed shapes. For region queries, it performs an intersection test to find all indexed
      * shapes that overlap with the query region.
      *
      * @param query   The query shape, must be either {@link Point} or {@link Region}
      * @param visitor The visitor that processes each matching entry through its visitData() method
      * @throws IllegalArgumentException if query is not a Point or Region, or if its dimension
      *         doesn't match the R-tree's dimension
      * @see #intersectionQuery(IShape, IVisitor)
      * @see Region
      * @see Point
      */
    public void pointLocationQuery(final IShape query, final IVisitor visitor) {
        // Validate dimensions match before proceeding
        if (query.getDimension() != dimension) {
            throw new IllegalArgumentException("pointLocationQuery: Shape has the wrong number of dimensions.");
        }

        // Convert Point to Region if needed for consistent processing
        Region region;
        if (query instanceof Point) {
            Point point = (Point) query;
            region = new Region(point, point); // Zero-area region for exact point location
        } else if (query instanceof Region) {
            region = (Region) query;
        } else {
            throw new IllegalArgumentException("pointLocationQuery: IShape must be Point or Region only.");
        }

        // Use intersection query for efficient implementation
        rangeQuery(SpatialIndex.IntersectionQuery, region, visitor);
    }


    /**
      * Performs a k-nearest neighbor (kNN) query on the R-tree to find the k closest objects
      * to a given query shape. The search uses a priority queue-based best-first traversal
      * strategy to efficiently find the nearest neighbors.
      *
      * @param k       The number of nearest neighbors to find. Must be positive.
      * @param query   The query shape used as the reference point for distance calculations.
      *               Must have the same dimension as the R-tree.
      * @param visitor A visitor implementation that processes the nodes and data entries
      *               encountered during the search. Used for collecting results and statistics.
      * @param nnc     A nearest neighbor comparator that defines how distances between shapes
      *               are calculated. This allows for custom distance metrics.
      * @throws IllegalArgumentException if query dimension doesn't match the R-tree dimension
      *                                 or if k is less than 1
      * @see NNComparator
      * @see IVisitor
      * @see INearestNeighborComparator
      */
    public void nearestNeighborQuery(int k, final IShape query, final IVisitor visitor, final INearestNeighborComparator nnc) {
        if (query.getDimension() != dimension) {
            throw new IllegalArgumentException("nearestNeighborQuery: Shape has the wrong number of dimensions.");
        }

        // Use initial capacity hint and explicit comparator for better performance
        PriorityQueue<NNEntry> queue = new PriorityQueue<>(100, Comparator.comparingDouble(NNEntry::getSpatialCost));

        // Read the root node
        BaseNode rootNode = readNode(rootID);
        queue.add(new NNEntry(rootNode, 0.0));

        int resultsFound = 0;
        double kthDistance = 0.0;

        while (!queue.isEmpty()) {
            NNEntry current = queue.poll();

            if (current.entry instanceof BaseNode) {
                // Process internal node
                BaseNode node = (BaseNode) current.entry;
                visitor.visitNode(node);

                // Process each child of the node
                for (int i = 0; i < node.children; i++) {
                    IEntry childEntry;

                    // Create appropriate entry based on node level
                    if (node.level == 0) {
                        // Leaf node - create data entry
                        childEntry = new Data(node.nodeData.data[i], node.mbr[i], node.identifiers[i]);
                    } else {
                        // Internal node - read child node
                        childEntry = readNode(node.identifiers[i]);
                    }

                    // Calculate distance and add to queue
                    double distance = nnc.getMinimumDistance(query, childEntry);
                    queue.add(new NNEntry(childEntry, distance));
                }
            } else {
                // Early termination - we've found k results and current distance exceeds kth distance
                if (resultsFound >= k && current.getSpatialCost() > kthDistance) {
                    break;
                }

                // Process data entry
                visitor.visitData((IData) current.entry);
                stats.queryResults++;
                resultsFound++;
                kthDistance = current.getSpatialCost();
            }
        }
    }

    // TODO FIRST FIX
//    public void nearestNeighborQuery(int k, final IShape query, final IVisitor visitor, final INearestNeighborComparator nnc) {
//        if (query.getDimension() != dimension) {
//            throw new IllegalArgumentException("nearestNeighborQuery: Shape has the wrong number of dimensions.");
//        }
//
//        PriorityQueue<NNEntry> queue = new PriorityQueue<>(100, Comparator.comparingDouble(e -> e.minDistance));
//        BaseNode rootNode = readNode(rootID);
//        queue.add(new NNEntry(rootNode, 0.0));
//
//        int resultsFound = 0;
//        double kthDistance = Double.POSITIVE_INFINITY;
//
//        while (!queue.isEmpty()) {
//            NNEntry current = queue.poll();
//
//            // Stop if the current entry's cost exceeds kthDistance
//            if (resultsFound >= k && current.minDistance > kthDistance) {
//                break;
//            }
//
//            if (current.node instanceof BaseNode) {
//                BaseNode node = (BaseNode) current.node;
//                visitor.visitNode(node);
//
//                for (int i = 0; i < node.children; i++) {
//                    IEntry childEntry = (node.level == 0)
//                        ? new Data(node.nodeData.data[i], node.mbr[i], node.identifiers[i])
//                        : readNode(node.identifiers[i]);
//
//                    double distance = nnc.getMinimumDistance(query, childEntry);
//
//                    // Prune entries that are farther than kthDistance
//                    if (resultsFound < k || distance < kthDistance) {
//                        queue.add(new NNEntry(childEntry, distance));
//                    }
//                }
//            } else {
//                visitor.visitData((IData) current.node);
//                stats.queryResults++;
//                resultsFound++;
//
//                // Update kthDistance only after finding k results
//                if (resultsFound == k) {
//                    kthDistance = current.minDistance;
//                }
//            }
//        }
//    }

    // TODO SECOND FIX
//    public void nearestNeighborQuery(int k, final IShape query, final IVisitor visitor, final INearestNeighborComparator nnc) {
//        if (k <= 0) {
//            // Or throw IllegalArgumentException, depending on desired behavior for k=0 or negative k
//            return;
//        }
//        if (query.getDimension() != dimension) {
//            throw new IllegalArgumentException("nearestNeighborQuery: Shape has the wrong number of dimensions.");
//        }
//
//        // Min-priority queue for R-Tree nodes and data entries to visit (candidates)
//        PriorityQueue<NNEntry> candidateQueue = new PriorityQueue<>(100, Comparator.comparingDouble(e -> e.minDistance));
//
//        BaseNode rootNode = readNode(rootID);
//        if (rootNode == null) {
//            return; // Empty tree
//        }
//
//        // Calculate actual distance to the root node's MBR
//        double initialDistanceToRoot = nnc.getMinimumDistance(query, rootNode); // rootNode is an IEntry
//        candidateQueue.add(new NNEntry(rootNode, initialDistanceToRoot));
//
//        // Max-priority queue to store the K best data entries (NNEntry objects) found so far.
//        // The NNEntry with the largest cost (farthest) will be at the top.
//        PriorityQueue<NNEntry> resultHeap = new PriorityQueue<>(k + 1, Comparator.comparingDouble((NNEntry e) -> e.minDistance).reversed());
//
//        while (!candidateQueue.isEmpty()) {
//            NNEntry currentCandidate = candidateQueue.poll();
//            double currentCandidateDistance = currentCandidate.minDistance;
//
//            // Pruning optimization:
//            // If resultHeap is full (has k items) and the current best candidate from candidateQueue
//            // is already farther than or equal to the k-th item in resultHeap,
//            // then no further items in candidateQueue can be among the k-NN.
//            if (resultHeap.size() == k && currentCandidateDistance >= resultHeap.peek().minDistance) {
//                break;
//            }
//
//            if (currentCandidate.node instanceof BaseNode) { // It's an R-Tree node (internal or leaf node wrapper)
//                BaseNode node = (BaseNode) currentCandidate.node;
//                visitor.visitNode(node); // For statistics/traversal tracking
//
//                for (int i = 0; i < node.children; i++) {
//                    IEntry childEntry;
//                    if (node.level == 0) { // Leaf node: children are data entries
//                        // Assuming Data constructor: Data(Object actualData, IShape mbr, int id)
//                        // and node.nodeData, node.mbr, node.identifiers are populated correctly.
//                        childEntry = new Data(node.nodeData.data[i], node.mbr[i], node.identifiers[i]);
//                    } else { // Internal node: children are other R-Tree nodes
//                        childEntry = readNode(node.identifiers[i]);
//                    }
//
//                    if (childEntry == null) continue; // Should not happen in a valid tree
//
//                    double childDistance = nnc.getMinimumDistance(query, childEntry);
//
//                    // Add to candidateQueue if this child might contain a k-NN:
//                    // - If resultHeap isn't full yet, or
//                    // - If this child is closer than the current k-th farthest item in resultHeap.
//                    if (resultHeap.size() < k || childDistance < resultHeap.peek().minDistance) {
//                        candidateQueue.add(new NNEntry(childEntry, childDistance));
//                    }
//                }
//            } else { // It's a Data entry (IData)
//                // currentCandidate.node is IData, currentCandidateDistance is its distance to query.
//
//                if (resultHeap.size() < k) {
//                    resultHeap.add(currentCandidate); // Add if we don't have k items yet
//                } else if (currentCandidateDistance < resultHeap.peek().minDistance) {
//                    // If resultHeap is full, but this data item is closer than the farthest in the heap
//                    resultHeap.poll(); // Remove the farthest (largest distance)
//                    resultHeap.add(currentCandidate); // Add the new, closer one
//                }
//                // If currentCandidateDistance == resultHeap.peek().cost and resultHeap is full,
//                // we don't add it, effectively preferring items already in the heap or found earlier.
//                // This helps strictly limit to k items.
//            }
//        }
//
//        // After processing, resultHeap contains the k-nearest neighbors (or fewer if less than k items exist).
//        // Transfer them to the visitor. They will be polled from resultHeap (max-heap)
//        // in decreasing order of distance. We can reverse to visit in increasing order if desired.
//        List<NNEntry> finalResultsList = new ArrayList<>(resultHeap.size());
//        while(!resultHeap.isEmpty()) {
//            finalResultsList.add(resultHeap.poll()); // Polls from max-heap (largest distance first)
//        }
//        java.util.Collections.reverse(finalResultsList); // Now smallest distance first (optional, but good for consistency)
//
//        for (NNEntry nnEntry : finalResultsList) {
//            visitor.visitData((IData) nnEntry.node); // nnEntry.node here is an IData
//            stats.queryResults++;
//        }
//    }

// TODO THIRD FIX
//    // Helper classes (can be private static inner classes in BaseRTree)
//    private static class NNEntryNode {
//        INode node; // This will be a BaseNode instance
//        double distance; // Distance from query to this node's MBR
//
//        NNEntryNode(INode node, double distance) {
//            this.node = node;
//            this.distance = distance;
//        }
//    }
//
//    private static class NNEntryData {
//        IData data;
//        double distance; // Actual distance from query to this data item's shape
//
//        NNEntryData(IData data, double distance) {
//            this.data = data;
//            this.distance = distance;
//        }
//    }
//
//    // This method contains the detailed k-NN logic.
//    // It should be called by the public nearestNeighborQuery method.
//    // You can make this method private or protected.
//    // public void nearestNeighborQuery(int k, final IShape query, final IVisitor visitor, final INearestNeighborComparator nnc) {
//    // The method signature below matches one of the common patterns for R-Tree kNN.
//    // Ensure it fits into your class structure, possibly as a private helper.
//    // The public method at line 1038 expects to call a method with this signature.
//    public void nearestNeighborQuery(int k, final IShape query, final IVisitor visitor, final INearestNeighborComparator nnc) {
//        // k < 1 check is handled by the public wrapper at line 1038
//        if (query.getDimension() != dimension) {
//            throw new IllegalArgumentException("nearestNeighborQuery: Shape has the wrong number of dimensions.");
//        }
//
//        // Min-priority queue for R-Tree nodes to visit (candidates).
//        PriorityQueue<NNEntryNode> candidateNodeQueue = new PriorityQueue<>(Comparator.comparingDouble(e -> e.distance));
//
//        // Max-priority queue to store the K best data entries found so far.
//        PriorityQueue<NNEntryData> resultHeap = new PriorityQueue<>(Math.max(1, k), Comparator.comparingDouble((NNEntryData e) -> e.distance).reversed());
//
//        BaseNode rootNode = readNode(rootID);
//        if (rootNode == null) {
//            return; // Empty tree
//        }
//
//        // Add root to candidate queue. rootNode is an IEntry, so nnc works.
//        candidateNodeQueue.add(new NNEntryNode(rootNode, nnc.getMinimumDistance(query, rootNode)));
//
//        while (!candidateNodeQueue.isEmpty()) {
//            NNEntryNode currentCandidate = candidateNodeQueue.poll();
//            BaseNode node = (BaseNode) currentCandidate.node; // readNode returns BaseNode
//            double nodeMinDistToQuery = currentCandidate.distance;
//
//            // Pruning: if node's MBR is farther than k-th result, skip.
//            if (resultHeap.size() == k && nodeMinDistToQuery >= resultHeap.peek().distance) {
//                continue;
//            }
//
//            visitor.visitNode(node);
//
//            if (node.isLeaf()) { // Leaf node (BaseNode's level == 0)
//                for (int i = 0; i < node.children; ++i) { // node.children is count of data entries
//                    NodeData payload = null;
//                    // node.nodeData might be null if not used, or data array might be sparse
////                    if (node.nodeData != null && node.nodeData.data != null && i < node.nodeData.data.length) {
////                        payload = new NodeData(node.nodeData.data[i]);
////                    } else {
////                        payload = new NodeData(null); // Default or indicate missing payload
////                    }
//
//                    // node.mbr[i] is the Region (IShape) of the data entry
//                    // node.identifiers[i] is the ID of the data entry
//                    IData dataEntry = new Data(payload, node.mbr[i], node.identifiers[i]);
//                    double actualDistanceToData = nnc.getMinimumDistance(query, dataEntry);
//
//                    if (resultHeap.size() < k) {
//                        resultHeap.add(new NNEntryData(dataEntry, actualDistanceToData));
//                    } else if (actualDistanceToData < resultHeap.peek().distance) {
//                        resultHeap.poll(); // Remove the farthest
//                        resultHeap.add(new NNEntryData(dataEntry, actualDistanceToData));
//                    }
//                }
//            } else { // Index node (BaseNode's level > 0)
//                for (int i = 0; i < node.children; ++i) { // node.children is count of child nodes
//                    // node.mbr[i] is the MBR (IShape) of the child node.
//                    IShape childEntryMBR = node.mbr[i];
//                    double childMinDistToQuery = nnc.getMinimumDistance(query, (IEntry) childEntryMBR);
//
//                    // Pruning before reading and adding child node to candidateQueue:
//                    if (resultHeap.size() == k && childMinDistToQuery >= resultHeap.peek().distance) {
//                        continue;
//                    }
//
//                    BaseNode childNode = readNode(node.identifiers[i]);
//                    if (childNode != null) {
//                        candidateNodeQueue.add(new NNEntryNode(childNode, childMinDistToQuery));
//                    }
//                }
//            }
//        }
//
//        // Extract results from heap and visit them in order of increasing distance.
//        List<IData> finalResultsList = new ArrayList<>(resultHeap.size());
//        while(!resultHeap.isEmpty()) {
//            finalResultsList.add(resultHeap.poll().data);
//        }
//        Collections.reverse(finalResultsList);
//
//        for (IData dataItem : finalResultsList) {
//            visitor.visitData(dataItem);
//            if (this.stats != null) {
//                this.stats.queryResults++;
//            }
//        }
//    }

    /**
      * Performs a k-nearest neighbor (kNN) query using the standard Euclidean distance metric.
      * This is a convenience method that uses the default {@link NNComparator} implementation
      * to find the k closest objects to the query shape.
      *
      * @param k       Number of nearest neighbors to find (must be greater than 0)
      * @param query   Query shape used as the reference point for distance calculations.
      *               Must have the same number of dimensions as the R-tree
      * @param visitor Visitor implementation that processes each result during the search.
      *               The visitor's visitData() method is called for each matching entry,
      *               and visitNode() is called for each traversed node
      * @throws IllegalArgumentException if k is less than 1 or if query's dimension
      *         doesn't match the R-tree's dimension
      * @see NNComparator#instance()
      * @see #nearestNeighborQuery(int, IShape, IVisitor, INearestNeighborComparator)
      */
    public void nearestNeighborQuery(int k, final IShape query, final IVisitor visitor) {
        if (k < 1) {
            throw new IllegalArgumentException("nearestNeighborQuery: k must be greater than 0");
        }
        if (query.getDimension() != dimension) {
            throw new IllegalArgumentException("nearestNeighborQuery: Shape has the wrong number of dimensions.");
        }
        // Use cached comparator instance instead of creating a new one each time
        nearestNeighborQuery(k, query, visitor, NNComparator.instance());
    }


    /**
      * Performs a range query on the R-tree to find all objects that satisfy the specified spatial relationship
      * with the query shape. The query can be either a containment query (where objects must be completely
      * contained within the query shape) or an intersection query (where objects must overlap with the query shape).
      *
      * @param type    The type of query to perform:
      *               {@link SpatialIndex#ContainmentQuery} for containment queries,
      *               {@link SpatialIndex#IntersectionQuery} for intersection queries
      * @param query   The query shape used to define the spatial region of interest.
      *               Must have the same number of dimensions as the R-tree
      * @param visitor A visitor object that processes each matching node and data entry.
      *               Its visitNode() method is called for each traversed node,
      *               and visitData() is called for each matching entry
      * @see IVisitor
      * @see #containmentQuery(IShape, IVisitor)
      * @see #intersectionQuery(IShape, IVisitor)
      */
    private void rangeQuery(int type, final IShape query, final IVisitor visitor) {
        // Use ArrayDeque instead of Stack for better performance
        Deque<BaseNode> nodeQueue = new ArrayDeque<>();
        BaseNode root = readNode(rootID);

        // Early check to avoid unnecessary processing
        if (root.children > 0 && query.intersects(root.nodeMBR)) {
            nodeQueue.push(root);
        }

        while (!nodeQueue.isEmpty()) {
            BaseNode currentNode = nodeQueue.pop();

            // Process leaf nodes (data nodes)
            if (currentNode.level == 0) {
                visitor.visitNode(currentNode);

                // Process each entry in the leaf node
                for (int child = 0; child < currentNode.children; child++) {
                    // Check if entry matches query criteria
                    boolean matches = (type == SpatialIndex.ContainmentQuery)
                        ? query.contains(currentNode.mbr[child])
                        : query.intersects(currentNode.mbr[child]);

                    if (matches) {
                        Data data = new Data(currentNode.nodeData.data[child],
                                             currentNode.mbr[child],
                                             currentNode.identifiers[child]);
                        visitor.visitData(data);
                        stats.queryResults++;
                    }
                }
            }
            // Process internal nodes
            else {
                visitor.visitNode((INode) currentNode);

                // Add children whose MBRs intersect with query
                for (int child = 0; child < currentNode.children; child++) {
                    if (query.intersects(currentNode.mbr[child])) {
                        nodeQueue.push(readNode(currentNode.identifiers[child]));
                    }
                }
            }
        }
    }


    /**
       * Performs a self-join query on the R-tree to find pairs of objects that intersect
       * within a given query region. For objects A and B in the tree, the pairs (A,B) are
       * reported if:
       *
       * 1. A and B intersect each other
       * 2. Both A and B intersect the query region
       * 3. A.id < B.id (to avoid reporting both (A,B) and (B,A))
       *
       * The computational complexity is O(n * log n) in the average case, where n is the
       * number of objects in the query region. In the worst case (high overlap), it can
       * degrade to O(n²).
       *
       * @param query   The query region that constrains the search space.
       *               Must have the same number of dimensions as the R-tree.
       * @param visitor A visitor implementation that processes matching object pairs.
       *               Its visitNode() is called for each node traversal,
       *               and visitData() is called with each matching pair (A,B).
       * @throws IllegalArgumentException if query's dimension does not match the R-tree's dimension
       * @see ISpatialIndex#intersectionQuery
       */
    public void selfJoinQuery(final IShape query, IVisitor visitor) {
        if (query.getDimension() != dimension) {
            throw new IllegalArgumentException("selfJoinQuery: Shape has the wrong number of dimensions.");
        }

        Region mbr = query.getMBR();
        selfJoinQuery(rootID, rootID, mbr, visitor);
    }


    /**
       * Internal recursive method to perform a self-join query on the R-tree, finding all pairs
       * of objects (A,B) that satisfy:
       * - A intersects B
       * - Both A and B intersect the query region
       * - A.id < B.id (to avoid duplicate pairs)
       *
       * <p>The algorithm uses a depth-first traversal strategy with pruning based on MBR relationships.
       * Time complexity: O(n * log n) average case, O(n²) worst case where n is the number of objects
       * in the query region.
       *
       * @param id1         Identifier of the first R-tree node being compared
       * @param id2         Identifier of the second R-tree node being compared
       * @param queryRegion The spatial region that constrains the search space
       * @param visitor     Visitor that processes each matching pair through its visitData() method
       */
    private void selfJoinQuery(int id1, int id2, final Region queryRegion, IVisitor visitor) {
        BaseNode node1 = readNode(id1);
        BaseNode node2 = readNode(id2);
        visitor.visitNode(node1);
        visitor.visitNode(node2);

        for (int childIndex1 = 0; childIndex1 < node1.getChildrenCount(); ++childIndex1) {
            // Early filtering using the query region
            if (!queryRegion.intersects(node1.mbr[childIndex1])) {
                continue;
            }

            for (int childIndex2 = 0; childIndex2 < node2.getChildrenCount(); ++childIndex2) {
                // Skip if second child doesn't intersect with query region or first child
                if (!queryRegion.intersects(node2.mbr[childIndex2]) ||
                    !node1.mbr[childIndex1].intersects(node2.mbr[childIndex2])) {
                    continue;
                }

                if (node1.getLevel() == 0) { // Leaf nodes - report data pairs
                    // Verify both nodes are at the same level
                    assert node2.getLevel() == 0 : "Both nodes should be leaves in self-join.";

                    int dataId1 = node1.getChildIdentifier(childIndex1);
                    int dataId2 = node2.getChildIdentifier(childIndex2);

                    // Process pairs only once (avoid duplicates and self-pairs)
                    if (dataId1 < dataId2) {
                        ArrayList<IData> pair = new ArrayList<>(2);
                        pair.add(new Data(node1.nodeData, node1.mbr[childIndex1], dataId1));
                        pair.add(new Data(node2.nodeData, node2.mbr[childIndex2], dataId2));
                        visitor.visitData(pair);
                        stats.queryResults++; // Update query statistics
                    }
                } else { // Internal nodes - recursive descent
                    // Verify both nodes are at the same level
                    assert node1.getLevel() == node2.getLevel() : "Nodes in self-join should be at the same level.";

                    // Calculate intersection of query region with the two node MBRs
                    Region mbr1 = node1.mbr[childIndex1];
                    Region mbr2 = node2.mbr[childIndex2];
                    Region intersection = mbr1.getIntersectingRegion(mbr2);
                    Region refinedQueryRegion = queryRegion.getIntersectingRegion(intersection);

                    // Only recurse if there's a meaningful intersection
                    if (refinedQueryRegion.getArea() > 0.0) {
                        selfJoinQuery(
                            node1.getChildIdentifier(childIndex1),
                            node2.getChildIdentifier(childIndex2),
                            refinedQueryRegion,
                            visitor
                        );
                    }
                }
            }
        }
    }

    /**
      * Executes a custom query strategy on the R-tree, enabling flexible tree traversal patterns.
      * This method allows implementation of specialized search algorithms by letting the query
      * strategy determine the traversal order of nodes.
      *
      * <p>The strategy implementation can maintain its own state and use custom logic to:
      * <ul>
      *   <li>Choose which nodes to visit next in the tree hierarchy
      *   <li>Process node data during traversal
      *   <li>Control when to terminate the traversal
      * </ul>
      *
      * <p>The traversal continues until either:
      * <ul>
      *   <li>The strategy indicates completion by returning false in {@code continueSearch}
      *   <li>There are no more nodes to visit
      * </ul>
      *
      * @param queryStrategy Implementation of {@link IQueryStrategy} that controls the
      *                     traversal logic and node processing. Must not be null
      * @throws IllegalArgumentException if queryStrategy is null
      * @see IQueryStrategy#getNextEntry
      */
    public void queryStrategy(final IQueryStrategy queryStrategy) {
        if (queryStrategy == null) {
            throw new IllegalArgumentException("Query strategy cannot be null");
        }

        // Use direct variable instead of single-element array for clarity and performance
        int nextNodeId = rootID;
        boolean hasNext = true;

        while (hasNext) {
            BaseNode currentNode = readNode(nextNodeId);
            int[] nextId = new int[1];
            boolean[] continueSearch = new boolean[1];

            queryStrategy.getNextEntry(currentNode, nextId, continueSearch);

            nextNodeId = nextId[0];
            hasNext = continueSearch[0];
        }
    }





    // ===================================
    //          INNER CLASSES
    // ===================================

    /*
     * This class is used to compare the distances of two entries.
     * It is used in the nearest neighbor query to determine the order of entries.
     */
    static class NNComparator implements INearestNeighborComparator {
        private static NNComparator instance;

        private NNComparator() {
            // Private constructor to prevent instantiation
        }

        public static synchronized NNComparator instance() {
            if (instance == null) {
                instance = new NNComparator();
            }
            return instance;
        }

        @Override
        public double getMinimumDistance(IShape query, IEntry e) {
            return query.getMinimumDistance(e.getShape());
        }
    }

    /*
     * This class is used to validate the structure of the R-tree index.
     * It contains the parent MBR and the node being validated.
     */
    static class ValidateEntry {

        Region parentMBR;
        BaseNode node;

        ValidateEntry(Region parentMBR, BaseNode node) {
            this.parentMBR = parentMBR;
            this.node = node;
        }
    }

    /*
     * This class is used to represent an entry in the R-tree.
     * It contains the identifier, shape, and data associated with the entry.
     */
    public static class Data implements IData {
        int id;
        Region shape;
        NodeData data;

        public Data(NodeData data, Region mbr, int id) {
            this.id = id;
            this.shape = mbr;
            this.data = data;
        }

        @Override
        public int getIdentifier() {
            return id;
        }

        @Override
        public IShape getShape() {
            return new Region(shape);
        }

        @Override
        public NodeData getData() {
            return data;
        }

        @Override
        public String toString() {
            return String.format("Data [id=%d, shape=%s, data=%s]",
                id,
                shape != null ? shape : "null",
                data != null ? Arrays.toString(data.data) : "null");
        }
    }
}

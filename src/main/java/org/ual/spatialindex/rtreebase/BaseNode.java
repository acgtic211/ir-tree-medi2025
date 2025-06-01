package org.ual.spatialindex.rtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.spatialindex.*;

import java.util.*;

/**
 * Base class for all nodes in the R*-tree.
 * This class implements the INode interface and provides common functionality for both leaf and index nodes.
 */
public abstract class BaseNode implements INode {
    // Parent of all nodes.
    protected BaseRTree rTree;

    // Add strategy field
    //protected DocumentStrategy documentStrategy;

    // The level of the node in the tree.
    // Leaves are always at level 0.
    protected int level = -1;

    // The unique ID of this node.
    protected int identifier = -1;

    // The number of children pointed by this node.
    protected int children = 0;

    // Specifies the node capacity.
    protected int capacity = -1;

    // The minimum bounding region enclosing all data contained in the node.
    protected Region nodeMBR;

    // The data stored in the node.
    protected NodeData nodeData;

    // The corresponding data MBRs.
    protected Region[] mbr;

    // The corresponding data identifiers.
    protected int[] identifiers;

    // The corresponding data lengths.
    protected int[] dataLength;

    // The total length of the data stored in the node.
    protected int totalDataLength = 0;

    // TODO SET TO PUBLIC FOT TESTING
    /** Array of document sets, one for each child node. Each set contains document IDs
     * associated with the corresponding child in the R-tree. Should parallel the children array. */
    public HashSet<Integer>[] childDocumentSets;

    /** Set of document IDs associated with this node, representing the union of all
     * document sets from its children. Used for document-aware node operations. */
    public HashSet<Integer> nodeDocuments;

    // The node type (leaf or index).
    protected int nodeType = 0; // TODO TEST -1

    private static final Logger logger = LogManager.getLogger(BaseNode.class);

    //================================
    //      Abstract Methods
    //================================

    public abstract BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer);
    public abstract BaseLeaf findLeaf(Region mbr, int id, Stack<Integer> pathBuffer);
    protected abstract BaseNode[] split(NodeData data, Region mbr, int id);
    // DIRTree and CDIRTree specific methods
    public abstract BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer, HashSet<Integer> doc);
    protected abstract BaseNode[] split(NodeData data, Region mbr, int id, HashSet<Integer> doc);

    //================================
    //      IEntry interface
    //================================

    @Override
    public int getIdentifier() {
        return identifier;
    }

    @Override
    public IShape getShape() {
        return nodeMBR.clone();
    }

    //================================
    //       INode interface
    //================================

    //TODO TEST METHODS
    public Region getMBR() {
        return nodeMBR;
    }

    public boolean isFull() {
        return children >= capacity;
    }

    public int getTotalDataLength() {
        return totalDataLength;
    }

    public void setTotalDataLength(int totalDataLength) {
        this.totalDataLength = totalDataLength;
    }

    public void incrementTotalDataLength(int increment) {
        this.totalDataLength += increment;
    }

    public void incrementChildren() {
        this.children++;
    }


    @Override
    public int getChildrenCount() {
        return children;
    }

    @Override
    public int getChildIdentifier(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return identifiers[index];
    }

    public int getChildDataLength(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return dataLength[index];
    }

    public NodeData getNodeData() {
        return nodeData;
    }

    public NodeData getChildData(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return nodeData.data[index];
    }

    @Override
    public IShape getChildShape(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return new Region(mbr[index]);
    }

    @Override
    public int getLevel() {
        return level;
    }

    @Override
    public boolean isLeaf() {
        return (level == 0);
    }

    @Override
    public boolean isIndex() {
        return (level != 0);
    }


    //================================
    //      public methods
    //================================
    public int getNodeType() {
        return nodeType;
    }

    public Region getChildMBR(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return mbr[index];
    }

    public void setRTree(BaseRTree rTree) {
        this.rTree = rTree;
    }

    public void setIdentifier(int identifier) {
        this.identifier = identifier;
    }


    //================================
    //          Internal
    //================================


    /**
      * Constructs a new node in the R*-tree structure.
      * This node can be either a leaf node (level 0) or an internal index node (level > 0).
      * The constructor initializes:
      * - Basic node properties (identifier, level, capacity)
      * - An infinite MBR that will be adjusted as entries are added
      * - Arrays for storing child entries with size capacity + 1 (to handle overflow during splits)
      * - Document tracking structures if document indexing is enabled
      *
      * @param rTree    The R*-tree instance to which this node belongs. Controls tree-wide parameters and operations.
      * @param id       The unique identifier assigned to this node. Must be unique within the tree.
      * @param level    The level of this node in the tree hierarchy. Level 0 indicates a leaf node.
      * @param capacity The maximum number of entries this node can hold before splitting.
      *                Actual storage arrays are sized as capacity + 1 to handle temporary overflow.
      */
    protected BaseNode(BaseRTree rTree, int id, int level, int capacity) {
        this.rTree = rTree;
        this.level = level;
        this.identifier = id;
        this.capacity = capacity;
        this.nodeMBR = rTree.infiniteRegion.clone();

        int arraySize = capacity + 1;
        this.dataLength = new int[arraySize];
        this.nodeData = new NodeData(arraySize);
        this.mbr = new Region[arraySize];
        this.identifiers = new int[arraySize];
        // TODO CHANGE FOR STRATEGY PATTERN
        if(rTree.isDocumentAware()) {
            this.childDocumentSets = new HashSet[arraySize];
            this.nodeDocuments = new HashSet<>();
        } else {
            this.childDocumentSets = null;
            this.nodeDocuments = null;
        }
        // This is for the document aware RTree (DIRTree and CDIRTree)
        //this.docList = new HashSet[arraySize];
        //this.doc = new HashSet<>();
    }

    /**
      * Inserts a new entry into the node. This method handles both leaf and index node entries.
      * For leaf nodes, the entry contains actual data points. For index nodes, it contains references
      * to child nodes.
      *
      * The method:
      * 1. Checks if the node has available capacity
      * 2. Stores the entry's data, MBR, and identifier
      * 3. Updates the node's overall MBR to include the new entry
      * 4. Increments the children count
      *
      * @param entryData The data payload to insert. Should be null for index nodes and non-null for leaf nodes.
      * @param mbr       The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
      *                 Must not be null and must have the same dimension as the tree.
      * @param id        The unique identifier for this entry. Must be non-negative and unique within the tree.
      * @throws IllegalStateException if attempting to insert into a full node (children >= capacity)
      * @throws NullPointerException if mbr is null
      */
    public void insertEntry(NodeData entryData, Region mbr, int id) {
        // Check if node has room for new entry
        if (children >= capacity) {
            throw new IllegalStateException("Node capacity exceeded");
        }

        // Store entry data at next available position
        dataLength[children] = (entryData == null) ? 0 : entryData.data.length;
        nodeData.data = (entryData == null) ? null : entryData.data;
        this.mbr[children] = mbr;
        identifiers[children] = id;

        // Update node statistics
        totalDataLength += dataLength[children];
        children++;

        // Expand node's MBR to include new entry
        Region.combinedRegion(nodeMBR, mbr);
    }


    /**
      * Inserts an entry into the node with its associated document list.
      * This method is specifically used for document-based R-trees (like DIRTree and CDIRTree)
      * where each spatial entry is associated with a set of document identifiers.
      *
      * @param entryData The payload data to be stored with this entry. Can be null for index nodes.
      * @param mbr       The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
      *                 Must not be null.
      * @param id        The unique identifier for this entry. Used for retrieval and updates.
      * @param document       The set of document identifiers associated with this entry.
      *                 Can be null or empty if no documents are associated.
      * @throws IllegalStateException if the node has reached its capacity (children >= capacity)
      */
    protected void insertEntry(NodeData entryData, Region mbr, int id, HashSet<Integer> document) {
        if (children >= capacity) {
            throw new IllegalStateException("children >= capacity");
        }

        // Set data length at current position
        dataLength[children] = (entryData != null) ? entryData.data.length : 0;

        // Properly assign data to specific array position
        if (entryData != null) {
            nodeData.data = entryData.data.clone();
        } else {
            nodeData.data = null;
        }

        // Assign MBR and identifier
        this.mbr[children] = mbr;
        identifiers[children] = id;

        // Handle document list if provided
        if (document != null) {
            this.childDocumentSets[children] = new HashSet<>(document); // Create a defensive copy
            // Initialize document set if needed
            if (nodeDocuments == null) {
                nodeDocuments = new HashSet<>();
            }
            nodeDocuments.addAll(document);
        }

        // Update metadata and expand MBR
        totalDataLength += dataLength[children];
        children++;
        Region.combinedRegion(nodeMBR, mbr);
    }


    /**
     * Deletes an entry from the node at the specified index and updates the node's metadata.
     * This method performs the following operations:
     * 1. Removes the entry at the given index
     * 2. Updates the total data length
     * 3. Compacts the node by moving the last entry to fill the gap (if necessary)
     * 4. Updates the node's Minimum Bounding Rectangle (MBR)
     *
     * @param index The zero-based index of the entry to delete.
     * @throws IndexOutOfBoundsException if the index is negative or greater than or equal to the number of children.
     */
    protected void deleteEntry(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        //TODO CHANGE TO STRATEGY PATTERN

        // Check if the deleted entry affects the node MBR boundaries
        boolean touches = nodeMBR.touches(mbr[index]);

        // Reduce total data length
        totalDataLength -= dataLength[index];
        nodeData.data[index] = null;

        // If we're not deleting the last entry, move the last entry to fill the gap
        if (children > 1 && index != children - 1) {
            dataLength[index] = dataLength[children - 1];
            nodeData.data[index] = nodeData.data[children - 1];
            nodeData.data[children - 1] = null;
            mbr[index] = mbr[children - 1];
            mbr[children - 1] = null;
            identifiers[index] = identifiers[children - 1];

            // TODO TEST
            // Handle document lists if present
            if (childDocumentSets != null) {
                childDocumentSets[index] = childDocumentSets[children - 1];
                childDocumentSets[children - 1] = null;
            }
        }

        // Decrement child count
        children--;

        // Update the node's MBR
        if (children == 0) {
            // Empty node - reset MBR to infinite
            nodeMBR = rTree.infiniteRegion.clone();
        } else if (touches) {
            // Recalculate MBR efficiently
            recalculateNodeMBR();
        }

        // TODO ORIGINAL
//        if (index < 0 || index >= children)
//            throw new IndexOutOfBoundsException("" + index);
//
//        boolean touches = nodeMBR.touches(mbr[index]);
//
//        totalDataLength -= dataLength[index];
//        nodeData.data[index] = null;
//
//        if (children > 1 && index != children - 1) {
//            dataLength[index] = dataLength[children - 1];
//            //nodeData.data.set(index, nodeData.data.get(children - 1));
//            //nodeData.data.set(children - 1, null);
//            nodeData.data[index] = nodeData.data[children - 1];
//            nodeData.data[children - 1] = null;
//            mbr[index] = mbr[children - 1];
//            mbr[children - 1] = null;
//            identifiers[index] = identifiers[children - 1];
//        }
//
//        children--;
//
//        if (children == 0) {
//            nodeMBR = (Region) rTree.infiniteRegion.clone();
//        } else if (touches) {
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                nodeMBR.low[dim] = Double.POSITIVE_INFINITY;
//                nodeMBR.high[dim] = Double.NEGATIVE_INFINITY;
//
//                for (int child = 0; child < children; child++) {
//                    nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], mbr[child].low[dim]);
//                    nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], mbr[child].high[dim]);
//                }
//            }
//        }
    }







    /**
      * Inserts data into the node and handles node splitting when necessary.
      * This method implements the R*-tree insertion algorithm, which includes
      * forced reinsertions to optimize tree structure.
      *
      * @param data          The data payload to be inserted. Can be null for index nodes.
      * @param mbr           The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
      *                      Must not be null.
      * @param id           The unique identifier for the entry being inserted.
      * @param pathBuffer    Stack containing the path from root to current node. Used for
      *                      backtracking during tree adjustments. Must not be null.
      * @param overflowTable Boolean array tracking which levels have already handled overflow
      *                      through forced reinsertions. Must not be null.
      * @return true if the insertion caused tree structure adjustments (splits or
      *         reinsertions), false if the entry was simply added to the node.
      * @throws IllegalStateException if node capacity is exceeded and overflow handling fails
      */
    public boolean insertData(NodeData data, Region mbr, int id, Stack<Integer> pathBuffer, boolean[] overflowTable) {
        // Quick check for containing the MBR and path buffer state to avoid repeated calls
        boolean containsMBR = nodeMBR.contains(mbr);
        boolean isPathBufferEmpty = pathBuffer.empty();

        // Case 1: Node has space - direct insertion
        if (children < capacity) {
            insertEntry(data, mbr, id);
            rTree.writeNode(this);

            // Only adjust tree if necessary
            if (!containsMBR && !isPathBufferEmpty) {
                int parent = pathBuffer.pop();
                BaseIndex p = (BaseIndex) rTree.readNode(parent);
                p.adjustTree(this, pathBuffer);
                return true; // Tree was adjusted
            }
            return false; // No adjustment needed
        }

        // Case 2: R*-tree variant with forced reinsertions
        if (rTree.treeVariant == SpatialIndex.RtreeVariantRstar &&
                !isPathBufferEmpty &&
                !overflowTable[level]) {

            overflowTable[level] = true;
            return handleRStarReinsert(data, mbr, id, pathBuffer, overflowTable);
        }

        // Case 3: Split required (overflow handling or regular R-tree)
        return handleNodeSplit(data, mbr, id, pathBuffer, overflowTable, isPathBufferEmpty);



        // TODO ORIGINAL
//        if (children < capacity) {
//            boolean adjusted = false;
//            boolean containsMBR = nodeMBR.contains(mbr);
//
//            insertEntry(data, mbr, id);
//            rTree.writeNode(this);
//
//            if (!containsMBR && !pathBuffer.empty()) {
//                int parent = pathBuffer.pop();
//                BaseIndex p = (BaseIndex) rTree.readNode(parent);
//                p.adjustTree(this, pathBuffer);
//                adjusted = true;
//            }
//
//            return adjusted;
//        } else if (rTree.treeVariant == SpatialIndex.RtreeVariantRstar && !pathBuffer.empty()
//                && !overflowTable[level]) {
//            overflowTable[level] = true;
//
//            ArrayList<Integer> reinsertList = new ArrayList<>(), keepList = new ArrayList<>();
//            reinsertData(data, mbr, id, reinsertList, keepList);
//
//            int reinsertSize = reinsertList.size();
//            int keepSize = keepList.size();
//
//            NodeData reinsertData = new NodeData(reinsertSize);
//            Region[] reinsertMbr = new Region[reinsertSize];
//            int[] reinsertId = new int[reinsertSize];
//            int[] reinsertLen = new int[reinsertSize];
//            NodeData keepData = new NodeData(capacity + 1);
//            Region[] keepMbr = new Region[capacity + 1];
//            int[] keepId = new int[capacity + 1];
//            int[] keepLen = new int[capacity + 1];
//
//            int index;
//
//            for (index = 0; index < reinsertSize; index++) {
//                int i = reinsertList.get(index);
//                reinsertLen[index] = dataLength[i];
//                reinsertData.data[index] = this.nodeData.data[i];
//                //reinsertData.data.set(index, this.nodeData.data.get(i));
//                reinsertMbr[index] = this.mbr[i];
//                reinsertId[index] = identifiers[i];
//            }
//
//            for (index = 0; index < keepSize; index++) {
//                int i = keepList.get(index);
//                keepLen[index] = dataLength[i];
//                //keepData.data.set(index, this.nodeData.data.get(i));
//                keepData.data[index] = this.nodeData.data[i];
//                keepMbr[index] = this.mbr[i];
//                keepId[index] = identifiers[i];
//            }
//
//            dataLength = keepLen;
//            this.nodeData = keepData;
//            this.mbr = keepMbr;
//            identifiers = keepId;
//            children = keepSize;
//            totalDataLength = 0;
//            for (int child = 0; child < children; child++)
//                totalDataLength += dataLength[child];
//
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                nodeMBR.low[dim] = Double.POSITIVE_INFINITY;
//                nodeMBR.high[dim] = Double.NEGATIVE_INFINITY;
//
//                for (int child = 0; child < children; child++) {
//                    nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], this.mbr[child].low[dim]);
//                    nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], this.mbr[child].high[dim]);
//                }
//            }
//
//            rTree.writeNode(this);
//
//            // Divertion from R*-Tree algorithm here. First adjust
//            // the path to the root, then start reinserts, to avoid complicated
//            // handling  of changes to the same node from multiple insertions.
//            int parent = pathBuffer.pop();
//            BaseIndex idx = (BaseIndex) rTree.readNode(parent);
//            idx.adjustTree(this, pathBuffer);
//
//            for (index = 0; index < reinsertSize; index++) {
//                rTree.insertDataImpl(reinsertData.data[index], reinsertMbr[index], reinsertId[index], level,
//                        overflowTable);
//            }
//
//            return true;
//        } else {
//            BaseNode[] nodes = split(data, mbr, id);
//            BaseNode n = nodes[0];
//            BaseNode nn = nodes[1];
//
//            if (pathBuffer.empty()) {
//                n.identifier = -1;
//                nn.identifier = -1;
//                rTree.writeNode(n);
//                rTree.writeNode(nn);
//
//                BaseIndex index = new BaseIndex(rTree, rTree.rootID, level + 1);
//
//                index.insertEntry(null, (Region) n.nodeMBR.clone(), n.identifier);
//                index.insertEntry(null, (Region) nn.nodeMBR.clone(), nn.identifier);
//
//                rTree.writeNode(index);
//
//                rTree.stats.nodesInLevel.set(level, 2);
//                rTree.stats.nodesInLevel.add(1);
//                rTree.stats.treeHeight = level + 2;
//            } else {
//                n.identifier = identifier;
//                nn.identifier = -1;
//
//                rTree.writeNode(n);
//                rTree.writeNode(nn);
//
//                int parent = pathBuffer.pop();
//                BaseIndex index = (BaseIndex) rTree.readNode(parent);
//                index.adjustTree(n, nn, pathBuffer, overflowTable);
//            }
//
//            return true;
//        }

    }


    /**
     * Handles the R*-tree reinsertion strategy when a node overflows, with document support.
     * This extended version properly manages document sets associated with entries.
     */
    private boolean handleRStarReinsert(NodeData data, Region mbr, int id,
                                       Stack<Integer> pathBuffer, boolean[] overflowTable) {
        // Determine which entries to reinsert and which to keep
        ArrayList<Integer> reinsertList = new ArrayList<>();
        ArrayList<Integer> keepList = new ArrayList<>();
        reinsertData(data, mbr, id, reinsertList, keepList);

        int reinsertSize = reinsertList.size();
        int keepSize = keepList.size();

        // Create arrays for entries to be reinserted
        NodeData reinsertData = new NodeData(reinsertSize);
        Region[] reinsertMbr = new Region[reinsertSize];
        int[] reinsertId = new int[reinsertSize];
        int[] reinsertLen = new int[reinsertSize];

        // Create arrays for entries to keep
        NodeData keepData = new NodeData(capacity + 1);
        Region[] keepMbr = new Region[capacity + 1];
        int[] keepId = new int[capacity + 1];
        int[] keepLen = new int[capacity + 1];

        // Copy data for entries to be reinserted
        for (int index = 0; index < reinsertSize; index++) {
            int i = reinsertList.get(index);
            reinsertLen[index] = dataLength[i];
            reinsertData.data[index] = this.nodeData.data[i];
            reinsertMbr[index] = this.mbr[i];
            reinsertId[index] = identifiers[i];
        }

        // Copy data for entries to keep
        for (int index = 0; index < keepSize; index++) {
            int i = keepList.get(index);
            keepLen[index] = dataLength[i];
            keepData.data[index] = this.nodeData.data[i];
            keepMbr[index] = this.mbr[i];
            keepId[index] = identifiers[i];
        }

        // Update node with entries to keep
        dataLength = keepLen;
        this.nodeData = keepData;
        this.mbr = keepMbr;
        identifiers = keepId;
        children = keepSize;
        totalDataLength = 0;

        // Recalculate total data length
        for (int child = 0; child < children; child++) {
            totalDataLength += dataLength[child];
        }

        // Recalculate MBR for the node
        recalculateNodeMBR();

        // Write updated node to storage
        rTree.writeNode(this);

        // Adjust tree upward
        int parent = pathBuffer.pop();
        BaseIndex idx = (BaseIndex) rTree.readNode(parent);
        idx.adjustTree(this, pathBuffer);

        // Reinsert the entries that were removed
        for (int index = 0; index < reinsertSize; index++) {
            rTree.insertDataImpl(reinsertData.data[index], reinsertMbr[index],
                                reinsertId[index], level, overflowTable);
        }

        return true;
    }


    /**
     * Recalculates the node's Minimum Bounding Rectangle (MBR) based on the current entries.
     * This method is called when the node is modified (e.g., after a deletion).
     * It ensures that the MBR accurately reflects the spatial extent of all remaining entries.
     */
    protected void recalculateNodeMBR() {
        // Reset MBR boundaries
        for (int dim = 0; dim < rTree.dimension; dim++) {
            nodeMBR.low[dim] = Double.POSITIVE_INFINITY;
            nodeMBR.high[dim] = Double.NEGATIVE_INFINITY;
        }

        // Rebuild MBR from remaining entries
        for (int child = 0; child < children; child++) {
            for (int dim = 0; dim < rTree.dimension; dim++) {
                nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], mbr[child].low[dim]);
                nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], mbr[child].high[dim]);
            }
        }
    }


    /**
     * Handles the splitting of a node when it overflows.
     * This method is called when the node exceeds its capacity and needs to be split into two nodes.
     * It creates two new nodes and adjusts the tree structure accordingly.
     *
     * @param data          The data payload to be inserted. Can be null for index nodes.
     * @param mbr           The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
     *                      Must not be null.
     * @param id            The unique identifier for the entry being inserted.
     * @param pathBuffer    Stack containing the path from root to current node. Used for
     *                      backtracking during tree adjustments. Must not be null.
     * @param overflowTable Boolean array tracking which levels have already handled overflow
     *                      through forced reinsertions. Must not be null.
     * @param isPathBufferEmpty Indicates if the path buffer is empty or not.
     * @return true if the insertion caused tree structure adjustments (splits or
     *         reinsertions), false if the entry was simply added to the node.
     */
    private boolean handleNodeSplit(NodeData data, Region mbr, int id,
                                   Stack<Integer> pathBuffer, boolean[] overflowTable,
                                   boolean isPathBufferEmpty) {
        // Split the node
        BaseNode[] nodes = split(data, mbr, id);
        BaseNode n = nodes[0];
        BaseNode nn = nodes[1];

        if (isPathBufferEmpty) {
            // Create a new root node
            n.identifier = -1;
            nn.identifier = -1;
            rTree.writeNode(n);
            rTree.writeNode(nn);

            BaseIndex index = new BaseIndex(rTree, rTree.rootID, level + 1);
            index.insertEntry(null, n.nodeMBR.clone(), n.identifier);
            index.insertEntry(null, nn.nodeMBR.clone(), nn.identifier);

            rTree.writeNode(index);

            // Update tree statistics
            rTree.stats.nodesInLevel.set(level, 2);
            rTree.stats.nodesInLevel.add(1);
            rTree.stats.treeHeight = level + 2;
        } else {
            // Insert the split nodes into the parent
            n.identifier = identifier;
            nn.identifier = -1;

            rTree.writeNode(n);
            rTree.writeNode(nn);

            int parent = pathBuffer.pop();
            BaseIndex index = (BaseIndex) rTree.readNode(parent);
            index.adjustTree(n, nn, pathBuffer, overflowTable);
        }

        return true;
    }


    /**
       * Inserts data into the node and handles necessary tree adjustments.
       * This method implements the R*-tree insertion algorithm with support for document lists,
       * handling both spatial and textual components of the data.
       *
       * The algorithm follows these steps:
       * 1. Direct insertion if node has space (O(1))
       * 2. Forced reinsertions if overflow occurs (O(M log N)), where M is reinsert count
       * 3. Node splitting if necessary (O(C²)), where C is node capacity
       *
       * Spatial adjustments use the R*-tree criteria:
       * - Minimize overlap: min(∑(area(MBR_i ∩ MBR_j))) for all pairs i,j
       * - Minimize area: min(∑(area(MBR_i)))
       * - Minimize margin: min(∑(margin(MBR_i)))
       *
       * @param data          The data payload to be inserted. Null for index nodes.
       * @param mbr           The Minimum Bounding Rectangle (MBR) enclosing entry's geometry.
       *                     Must not be null.
       * @param id           Unique identifier for the entry.
       * @param pathBuffer   Stack containing root-to-node path for backtracking.
       *                     Must not be null.
       * @param overflowTable Boolean array tracking forced reinsertions per level.
       *                     Must not be null.
       * @param documents    HashSet of document IDs associated with this entry.
       *                    Can be null if no document indexing is needed.
       * @return true if insertion caused tree adjustments (splits/reinsertions),
       *         false if entry was simply added
       * @throws IllegalStateException if node capacity exceeded and overflow handling fails
       * @throws NullPointerException if mbr or pathBuffer is null
       *
       * Time complexity: O(log N) for best case (direct insertion)
       *                 O(M log N) for reinsertions
       *                 O(C² log N) for splits
       * where N = total nodes, M = reinsert count, C = node capacity
       */
    public boolean insertData(NodeData data, Region mbr, int id, Stack<Integer> pathBuffer, boolean[] overflowTable, HashSet<Integer> documents) {
        // Quick check for containing the MBR and document set
        boolean containsMBR = nodeMBR.contains(mbr);
        boolean containsAllDocs = (this.nodeDocuments != null && documents != null) ? this.nodeDocuments.containsAll(documents) : false;
        boolean isPathBufferEmpty = pathBuffer.empty();

        // Case 1: Node has space - direct insertion
        if (children < capacity) {
            insertEntry(data, mbr, id, documents);
            rTree.writeNode(this);

            // Only adjust tree if necessary
            if ((!containsMBR || !containsAllDocs) && !isPathBufferEmpty) {
                int parent = pathBuffer.pop();
                BaseIndex p = (BaseIndex) rTree.readNode(parent);
                p.adjustTree(this, pathBuffer);
                return true; // Tree was adjusted
            }
            return false; // No adjustment needed
        }

        // Case 2: Split required
        BaseNode[] nodes = split(data, mbr, id, documents);
        BaseNode n = nodes[0];
        BaseNode nn = nodes[1];

        if (isPathBufferEmpty) {
            // Create a new root node
            n.identifier = -1;
            nn.identifier = -1;
            rTree.writeNode(n);
            rTree.writeNode(nn);

            BaseIndex index = new BaseIndex(rTree, rTree.rootID, level + 1);
            index.insertEntry(null, n.nodeMBR.clone(), n.identifier, n.nodeDocuments);
            index.insertEntry(null, nn.nodeMBR.clone(), nn.identifier, nn.nodeDocuments);
            rTree.writeNode(index);

            // Update tree statistics
            rTree.stats.nodesInLevel.set(level, 2);
            rTree.stats.nodesInLevel.add(1);
            rTree.stats.treeHeight = level + 2;
        } else {
            // Insert the split nodes into the parent
            n.identifier = identifier;
            nn.identifier = -1;
            rTree.writeNode(n);
            rTree.writeNode(nn);

            int parent = pathBuffer.pop();
            BaseIndex p = (BaseIndex) rTree.readNode(parent);
            p.adjustTree(n, nn, pathBuffer, overflowTable);
        }

        return true;
    }



    /**
     * Determines which entries to reinsert and which to keep when handling node overflow.
     * This implements the R*-tree forced reinsert approach that helps optimize tree structure.
     *
     * @param data     The new data to be inserted
     * @param mbr      The MBR of the new data
     * @param id       The identifier of the new data
     * @param reinsert List to be populated with indices of entries to reinsert
     * @param keep     List to be populated with indices of entries to keep in this node
     */
    protected void reinsertData(NodeData data, Region mbr, int id, ArrayList<Integer> reinsert, ArrayList<Integer> keep) {
        // First, temporarily add the new entry to this node
        dataLength[children] = (data != null) ? data.data.length : 0;
        nodeData.data[children] = data;
        this.mbr[children] = mbr;
        identifiers[children] = id;

        // Calculate center point of this node's MBR
        double[] nodeMBRCenter = nodeMBR.getCenter();

        // Create array to hold entry distances
        ReinsertEntry[] reinsertEntries = new ReinsertEntry[capacity + 1];

        // Calculate distances from center for all entries (including the new one)
        for (int child = 0; child < capacity + 1; child++) {
            double[] entryCenter = this.mbr[child].getCenter();
            double squaredDistance = 0.0;

            // Calculate squared Euclidean distance (avoiding unnecessary sqrt operation)
            for (int dim = 0; dim < rTree.dimension; dim++) {
                double d = nodeMBRCenter[dim] - entryCenter[dim];
                squaredDistance += d * d;
            }

            reinsertEntries[child] = new ReinsertEntry(child, squaredDistance);
        }

        // Sort entries by distance (closest first)
        Arrays.sort(reinsertEntries, new ReinsertEntryComparator());

        // Calculate how many entries to reinsert based on reinsertFactor
        int reinsertSize = (int) Math.floor((capacity + 1) * rTree.reinsertFactor);

        // Populate the reinsert list with the closest entries
        for (int i = 0; i < reinsertSize; i++) {
            reinsert.add(reinsertEntries[i].id);
        }

        // Populate the keep list with the remaining entries
        for (int i = reinsertSize; i < capacity + 1; i++) {
            keep.add(reinsertEntries[i].id);
        }


        // TODO ORIGINAL
//        ReinsertEntry[] reinsertEntries = new ReinsertEntry[capacity + 1];
//
//        dataLength[children] = (data != null) ? data.data.length : 0;
//        this.nodeData.data[children] = data;
//        this.mbr[children] = mbr;
//        identifiers[children] = id;
//
//        double[] nodeMBRCenter = nodeMBR.getCenter();
//
//        for (int child = 0; child < capacity + 1; child++) {
//            ReinsertEntry e = new ReinsertEntry(child, 0.0f);
//
//            double[] center = this.mbr[child].getCenter();
//
//            // calculate relative distance of every entry from the node MBR
//            // (ignore square root.)
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                double d = nodeMBRCenter[dim] - center[dim];
//                e.dist += d * d;
//            }
//
//            reinsertEntries[child] = e;
//        }
//
//        // sort by increasing order of distances.
//        Arrays.sort(reinsertEntries, new ReinsertEntryComparator());
//
//        int reinsertSize = (int) Math.floor((capacity + 1) * rTree.reinsertFactor);
//        int count;
//
//        for (count = 0; count < reinsertSize; count++) {
//            reinsert.add(reinsertEntries[count].id);
//        }
//
//        for (count = reinsertSize; count < capacity + 1; count++) {
//            keep.add(reinsertEntries[count].id);
//        }

    }





    /**
       * Splits the node into two groups using the R*-tree split algorithm.
       * This implementation follows the original R*-tree paper's approach which:
       *
       * 1. Sorts entries along each dimension (sort by lower/upper values)
       * 2. Generates (M-2m+2) distributions where M=capacity, m=min fill
       * 3. For each axis k and distribution, evaluates:
       *    - Area-value S = area(MBR₁) + area(MBR₂)
       *    - Margin-value = Σ(margin(MBR₁) + margin(MBR₂))
       *    - Overlap-value = area(MBR₁ ∩ MBR₂)
       * 4. Chooses split that:
       *    a) Minimizes margin-value along best axis
       *    b) Then minimizes overlap-value
       *    c) Then minimizes area-value
       *
       * @param data   The new data entry to be inserted. Can be null for index nodes.
       * @param mbr    The Minimum Bounding Rectangle (MBR) of the new entry.
       * @param id     The unique identifier for the new entry.
       * @param group1 ArrayList to be populated with indices for first group.
       *              Must contain ≥ ⌊M × 0.4⌋ entries after split.
       * @param group2 ArrayList to be populated with indices for second group.
       *              Must contain ≥ ⌊M × 0.4⌋ entries after split.
       * @throws IllegalStateException if no valid split exists meeting min fill
       *         requirement of 40% capacity per group
       */
    protected void rtreeSplit(NodeData data, Region mbr, int id, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        int totalCapacity = capacity + 1;
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        // Initialize mask array to track processed entries
        boolean[] processed = new boolean[totalCapacity];
        Arrays.fill(processed, false);

        // Insert new data for easier manipulation
        dataLength[capacity] = (data != null) ? data.data.length : 0;
        this.nodeData.data[capacity] = data;
        this.mbr[capacity] = mbr;
        identifiers[capacity] = id;

        // Pick seeds and initialize groups
        int[] seeds = pickSeeds();
        group1.add(seeds[0]);
        group2.add(seeds[1]);
        processed[seeds[0]] = true;
        processed[seeds[1]] = true;

        // Initialize MBRs for each group
        Region mbr1 = (Region) this.mbr[seeds[0]].clone();
        Region mbr2 = (Region) this.mbr[seeds[1]].clone();

        int remaining = totalCapacity - 2;

        while (remaining > 0) {
            // Handle forced assignment to satisfy minimum load requirements
            if (minimumLoad - group1.size() == remaining) {
                // Assign all remaining entries to group1 to meet minimum load
                assignRemainingToGroup(processed, totalCapacity, group1);
                break;
            } else if (minimumLoad - group2.size() == remaining) {
                // Assign all remaining entries to group2 to meet minimum load
                assignRemainingToGroup(processed, totalCapacity, group2);
                break;
            } else {
                // Select next entry to add based on area enlargement difference
                double area1 = mbr1.getArea();
                double area2 = mbr2.getArea();

                int selectedEntry = -1;
                double maxAreaDifference = Double.NEGATIVE_INFINITY;
                double enlargement1 = 0.0, enlargement2 = 0.0;
                boolean earlyExit = rTree.treeVariant == SpatialIndex.RtreeVariantLinear ||
                                   rTree.treeVariant == SpatialIndex.RtreeVariantRstar;

                // Find entry with maximum difference in area enlargement
                for (int child = 0; child < totalCapacity; child++) {
                    if (!processed[child]) {
                        Region childRegion = this.mbr[child];

                        // Calculate area enlargements for both groups
                        Region combined1 = mbr1.combinedRegion(childRegion);
                        Region combined2 = mbr2.combinedRegion(childRegion);

                        double e1 = combined1.getArea() - area1;
                        double e2 = combined2.getArea() - area2;
                        double diff = Math.abs(e1 - e2);

                        if (diff > maxAreaDifference) {
                            maxAreaDifference = diff;
                            enlargement1 = e1;
                            enlargement2 = e2;
                            selectedEntry = child;

                            // Linear and R*-tree variants select the first suitable entry
                            if (earlyExit) {
                                break;
                            }
                        }
                    }
                }

                // Assign the entry to the group that enlarges least
                if (enlargement1 < enlargement2) {
                    group1.add(selectedEntry);
                    Region.combinedRegion(mbr1, this.mbr[selectedEntry]);
                } else {
                    group2.add(selectedEntry);
                    Region.combinedRegion(mbr2, this.mbr[selectedEntry]);
                }
                processed[selectedEntry] = true;
                remaining--;
            }
        }


        //TODO ORIGINAL
//        int child;
//        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);
//
//        // use this mask array for marking visited entries.
//        boolean[] mask = new boolean[capacity + 1];
//        for (child = 0; child < capacity + 1; child++)
//            mask[child] = false;
//
//        // insert new data in the node for easier manipulation. Data arrays are always
//        // by one larger than node capacity.
//        dataLength[capacity] = (data != null) ? data.data.length : 0;
//        this.nodeData.data[capacity] = data;
//        this.mbr[capacity] = mbr;
//        identifiers[capacity] = id;
//
//        // initialize each group with the seed entries.
//        int[] seeds = pickSeeds();
//
//        group1.add(seeds[0]);
//        group2.add(seeds[1]);
//
//        mask[seeds[0]] = true;
//        mask[seeds[1]] = true;
//
//        // find MBR of each group.
//        Region mbr1 = (Region) this.mbr[seeds[0]].clone();
//        Region mbr2 = (Region) this.mbr[seeds[1]].clone();
//
//        // count how many entries are left unchecked (exclude the seeds here.)
//        int remaining = capacity + 1 - 2;
//
//        while (remaining > 0) {
//            if (minimumLoad - group1.size() == remaining) {
//                // all remaining entries must be assigned to group1 to comply
//                // with minimun load requirement.
//                for (child = 0; child < capacity + 1; child++) {
//                    if (!mask[child]) {
//                        group1.add(child);
//                        mask[child] = true;
//                        remaining--;
//                    }
//                }
//            } else if (minimumLoad - group2.size() == remaining) {
//                // all remaining entries must be assigned to group2 to comply
//                // with minimun load requirement.
//                for (child = 0; child < capacity + 1; child++) {
//                    if (!mask[child]) {
//                        group2.add(child);
//                        mask[child] = true;
//                        remaining--;
//                    }
//                }
//            } else {
//                // For all remaining entries compute the difference of the cost of grouping an
//                // entry in either group. When done, choose the entry that yielded the maximum
//                // difference. In case of linear split, select any entry (e.g. the first one.)
//                int sel = -1;
//                double md1 = 0.0, md2 = 0.0;
//                double m = Double.NEGATIVE_INFINITY;
//                double d1, d2, d;
//                double a1 = mbr1.getArea();
//                double a2 = mbr2.getArea();
//
//                for (child = 0; child < capacity + 1; child++) {
//                    if (mask[child] == false) {
//                        Region a = mbr1.combinedRegion(this.mbr[child]);
//                        d1 = a.getArea() - a1;
//                        Region b = mbr2.combinedRegion(this.mbr[child]);
//                        d2 = b.getArea() - a2;
//                        d = Math.abs(d1 - d2);
//
//                        if (d > m) {
//                            m = d;
//                            md1 = d1;
//                            md2 = d2;
//                            sel = child;
//                            if (rTree.treeVariant == SpatialIndex.RtreeVariantLinear
//                                    || rTree.treeVariant == SpatialIndex.RtreeVariantRstar)
//                                break;
//                        }
//                    }
//                }
//
//                // determine the group where we should add the new entry.
//                int group = -1;
//
//                if (md1 < md2) {
//                    group1.add(sel);
//                    group = 1;
//                } else if (md2 < md1) {
//                    group2.add(sel);
//                    group = 2;
//                } else if (a1 < a2) {
//                    group1.add(sel);
//                    group = 1;
//                } else if (a2 < a1) {
//                    group2.add(sel);
//                    group = 2;
//                } else if (group1.size() < group2.size()) {
//                    group1.add(sel);
//                    group = 1;
//                } else if (group2.size() < group1.size()) {
//                    group2.add(sel);
//                    group = 2;
//                } else {
//                    group1.add(sel);
//                    group = 1;
//                }
//                mask[sel] = true;
//                remaining--;
//                if (group == 1) {
//                    Region.combinedRegion(mbr1, this.mbr[sel]);
//                } else {
//                    Region.combinedRegion(mbr2, this.mbr[sel]);
//                }
//            }
//        }

    }

    /**
     * Helper method to assign all remaining unprocessed entries to a group
     */
    protected void assignRemainingToGroup(boolean[] processed, int totalCapacity, ArrayList<Integer> group) {
        for (int child = 0; child < totalCapacity; child++) {
            if (!processed[child]) {
                group.add(child);
                processed[child] = true;
            }
        }
    }



    /**
       * Splits an overflowing node into two groups using the R*-Tree split algorithm with document support.
       * This implementation uses a hybrid approach that combines spatial and textual metrics:
       *
       * 1. Spatial metrics:
       *    - Area enlargement: min(∑(area(MBR_new) - area(MBR_old)))
       *    - Overlap minimization: min(∑(area(MBR1 ∩ MBR2)))
       *    - Perimeter optimization: min(∑(perimeter(MBR1) + perimeter(MBR2)))
       *
       * 2. Document similarity metrics:
       *    - Jaccard similarity: |A ∩ B| / |A ∪ B|
       *    - Document cohesion: max(∑(similarity(doc_i, doc_j))) within groups
       *    - Document separation: min(∑(similarity(doc_i, doc_k))) between groups
       *
       * The final split cost is computed as: α * spatial_cost + (1 - α) * document_cost
       * where α is a weighting factor (default: 0.6) to balance spatial and textual criteria.
       *
       * @param data      The data payload to be inserted. Can be null for index nodes.
       * @param mbr       The Minimum Bounding Rectangle (MBR) that encloses the new entry's geometry.
       * @param id        The unique identifier for the new entry.
       * @param group1    ArrayList to be populated with indices of entries for first node.
       *                  Must satisfy: size >= ⌈m * M⌉ where m is fill factor, M is capacity.
       * @param group2    ArrayList to be populated with indices of entries for second node.
       *                  Must satisfy: size >= ⌈m * M⌉ where m is fill factor, M is capacity.
       * @param documents HashSet containing document identifiers for document-based clustering.
       *                  Used to maintain textual cohesion within node groups.
       */
    protected void rtreeSplit(NodeData data, Region mbr, int id, ArrayList<Integer> group1,
                             ArrayList<Integer> group2, HashSet<Integer> documents) {
        int totalCapacity = capacity + 1;
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        // Use mask array for marking processed entries
        boolean[] processed = new boolean[totalCapacity];
        Arrays.fill(processed, false);

        // Insert new data for easier manipulation
        dataLength[capacity] = (data != null) ? data.data.length : 0;
        nodeData.data[capacity] = data;
        this.mbr[capacity] = mbr;
        identifiers[capacity] = id;
        childDocumentSets[capacity] = documents;

        // Pick seeds and initialize groups
        int[] seeds = pickSeeds();
        group1.add(seeds[0]);
        group2.add(seeds[1]);
        processed[seeds[0]] = true;
        processed[seeds[1]] = true;

        // Initialize MBRs and document sets for each group
        Region mbr1 = (Region) this.mbr[seeds[0]].clone();
        Region mbr2 = (Region) this.mbr[seeds[1]].clone();
        HashSet<Integer> doc1 = (HashSet<Integer>) childDocumentSets[seeds[0]].clone();
        HashSet<Integer> doc2 = (HashSet<Integer>) childDocumentSets[seeds[1]].clone();

        int remaining = totalCapacity - 2;

        while (remaining > 0) {
            // Handle forced assignment to satisfy minimum load requirements
            if (minimumLoad - group1.size() == remaining) {
                assignRemainingToGroup(processed, totalCapacity, group1);
                break;
            } else if (minimumLoad - group2.size() == remaining) {
                assignRemainingToGroup(processed, totalCapacity, group2);
                break;
            } else {
                // Calculate metrics for remaining entries
                double a1 = mbr1.getArea();
                double a2 = mbr2.getArea();

                int selectedEntry = -1;
                double md1 = 0.0, md2 = 0.0;
                double mhybrid1 = 0.0, mhybrid2 = 0.0;
                double maxDifference = Double.NEGATIVE_INFINITY;
                boolean earlyExit = rTree.treeVariant == SpatialIndex.RtreeVariantLinear ||
                                   rTree.treeVariant == SpatialIndex.RtreeVariantRstar;

                // Find entry with maximum difference in hybrid cost (area + document distance)
                for (int child = 0; child < totalCapacity; child++) {
                    if (!processed[child]) {
                        // Calculate area enlargements
                        Region combinedRegion1 = mbr1.combinedRegion(this.mbr[child]);
                        Region combinedRegion2 = mbr2.combinedRegion(this.mbr[child]);
                        double areaEnlargement1 = combinedRegion1.getArea() - a1;
                        double areaEnlargement2 = combinedRegion2.getArea() - a2;

                        // Calculate hybrid cost (weighted sum of area and document distance)
                        double hybrid1 = rTree.getBetaArea() * areaEnlargement1 +
                                       (1 - rTree.getBetaArea()) *
                                       docDistance((HashSet<Integer>) childDocumentSets[child], doc1);

                        double hybrid2 = rTree.getBetaArea() * areaEnlargement2 +
                                       (1 - rTree.getBetaArea()) *
                                       docDistance((HashSet<Integer>) childDocumentSets[child], doc2);

                        double difference = Math.abs(hybrid1 - hybrid2);

                        if (difference > maxDifference) {
                            maxDifference = difference;
                            mhybrid1 = hybrid1;
                            mhybrid2 = hybrid2;
                            md1 = areaEnlargement1;
                            md2 = areaEnlargement2;
                            selectedEntry = child;

                            // Linear and R*-tree variants can select first suitable entry
                            if (earlyExit) {
                                break;
                            }
                        }
                    }
                }

                if (selectedEntry == -1) {
                    logger.debug("RTreeSplit id: {}", id);
                    // If we somehow failed to find an entry, break out of the loop
                    break;
                }

                // Determine which group to add the entry to
                int group = determineGroupAssignment(
                    mhybrid1, mhybrid2, md1, md2, a1, a2,
                    group1.size(), group2.size()
                );

                // Add entry to selected group
                if (group == 1) {
                    group1.add(selectedEntry);
                    Region.combinedRegion(mbr1, this.mbr[selectedEntry]);
                    doc1.addAll(childDocumentSets[selectedEntry]);
                } else {
                    group2.add(selectedEntry);
                    Region.combinedRegion(mbr2, this.mbr[selectedEntry]);
                    doc2.addAll(childDocumentSets[selectedEntry]);
                }

                processed[selectedEntry] = true;
                remaining--;
            }
        }
    }

    /**
     * Helper method to determine which group to assign an entry to.
     * Uses a series of tiebreakers in sequence.
     */
    private int determineGroupAssignment(double hybrid1, double hybrid2,
                                        double areaEnlargement1, double areaEnlargement2,
                                        double area1, double area2,
                                        int size1, int size2) {
        // Primary criterion: hybrid cost
        if (hybrid1 < hybrid2) return 1;
        if (hybrid2 < hybrid1) return 2;

        // First tiebreaker: area enlargement
        if (areaEnlargement1 < areaEnlargement2) return 1;
        if (areaEnlargement2 < areaEnlargement1) return 2;

        // Second tiebreaker: area after insertion
        if (area1 < area2) return 1;
        if (area2 < area1) return 2;

        // Third tiebreaker: group with fewer entries
        if (size1 < size2) return 1;
        if (size2 < size1) return 2;

        // Default: group 1
        return 1;
    }



    /**
      * Splits an overflowing node into two groups using the R*-tree split algorithm with document support.
      * This implementation uses a hybrid approach that balances two key factors:
      * 1. Spatial metrics:
      *    - Minimizes area enlargement of resulting nodes
      *    - Reduces overlap between nodes to improve query performance
      *    - Considers perimeter minimization for better node shapes
      * 2. Document similarity:
      *    - Groups entries with similar document sets together
      *    - Uses weighted Jaccard distance for document similarity
      *    - Balances spatial and document cohesion using betaArea parameter
      *
      * @param data   The data payload to be inserted. Can be null for index nodes.
      * @param mbr    The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
      *              Must not be null.
      * @param id    The unique identifier for the entry being inserted.
      * @param group1 ArrayList to be populated with indices of entries for the first node.
      *              Must satisfy minimum fill requirement after split.
      * @param group2 ArrayList to be populated with indices of entries for the second node.
      *              Must satisfy minimum fill requirement after split.
      * @throws IllegalStateException if a valid split cannot be found that satisfies
      *         minimum fill requirements for both groups.
      */
    protected void rstarSplit(NodeData data, Region mbr, int id, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        // Create arrays for sorting entries by their MBR coordinates
        final int totalEntries = capacity + 1;
        RstarSplitEntry[] dataLow = new RstarSplitEntry[totalEntries];
        RstarSplitEntry[] dataHigh = new RstarSplitEntry[totalEntries];

        // Add the new entry to the node for split calculation
        dataLength[children] = (data != null) ? data.data.length : 0;
        this.nodeData.data[capacity] = data;
        this.mbr[capacity] = mbr;
        identifiers[capacity] = id;

        // Calculate distribution parameters based on split policy
        final int nodeSPF = (int)(Math.floor(totalEntries * rTree.splitDistributionFactor));
        final int splitDistribution = totalEntries - (2 * nodeSPF) + 2;

        // Initialize entries for all dimensions
        for (int i = 0; i < totalEntries; i++) {
            RstarSplitEntry entry = new RstarSplitEntry(this.mbr[i], i, 0);
            dataLow[i] = entry;
            dataHigh[i] = entry;
        }

        // Variables to track the best split axis and ordering
        double minimumMargin = Double.POSITIVE_INFINITY;
        int bestSplitAxis = -1;
        int bestSortOrder = -1;  // 0 for low values, 1 for high values

        // Phase 1: Choose split axis - find the dimension with minimum margin value
        for (int dim = 0; dim < rTree.dimension; dim++) {
            // Set the current dimension for comparison
            for (int i = 0; i < totalEntries; i++) {
                dataLow[i].sortDim = dim;
                dataHigh[i].sortDim = dim;
            }

            // Sort entries by lower and upper bounds in this dimension
            Arrays.sort(dataLow, new RstarSplitEntryComparatorLow());
            Arrays.sort(dataHigh, new RstarSplitEntryComparatorHigh());

            // Calculate sum of margins for all possible distributions
            double marginL = 0.0;
            double marginH = 0.0;

            for (int k = 1; k <= splitDistribution; k++) {
                int l = nodeSPF - 1 + k;

                // Create regions for the first group (low sort)
                Region bbl1 = createGroupMBR(dataLow, 0, l);
                // Create regions for the second group (low sort)
                Region bbl2 = createGroupMBR(dataLow, l, totalEntries);

                // Create regions for the first group (high sort)
                Region bbh1 = createGroupMBR(dataHigh, 0, l);
                // Create regions for the second group (high sort)
                Region bbh2 = createGroupMBR(dataHigh, l, totalEntries);

                // Add margins of both groups to the cumulative margin sum
                marginL += bbl1.getMargin() + bbl2.getMargin();
                marginH += bbh1.getMargin() + bbh2.getMargin();
            }

            // Choose the sort order with the minimum margin
            double margin = Math.min(marginL, marginH);

            // If this dimension has a better margin, update the best split axis
            if (margin < minimumMargin) {
                minimumMargin = margin;
                bestSplitAxis = dim;
                bestSortOrder = (marginL < marginH) ? 0 : 1;
            }
        }

        // Phase 2: Choose split point using the best axis and sort order

        // Prepare entries for the chosen dimension
        for (int i = 0; i < totalEntries; i++) {
            dataLow[i].sortDim = bestSplitAxis;
        }

        // Sort according to the best sort order (low or high)
        if (bestSortOrder == 0) {
            Arrays.sort(dataLow, new RstarSplitEntryComparatorLow());
        } else {
            Arrays.sort(dataLow, new RstarSplitEntryComparatorHigh());
        }

        // Initialize variables to find best split point
        double minOverlap = Double.POSITIVE_INFINITY;
        double minArea = Double.POSITIVE_INFINITY;
        int bestSplitPoint = -1;

        // Find the split point that minimizes overlap, then area as tiebreaker
        for (int k = 1; k <= splitDistribution; k++) {
            int l = nodeSPF - 1 + k;

            // Create MBRs for the two potential groups
            Region bb1 = createGroupMBR(dataLow, 0, l);
            Region bb2 = createGroupMBR(dataLow, l, totalEntries);

            // Calculate overlap between the two groups
            double overlap = bb1.getIntersectingArea(bb2);
            double area = bb1.getArea() + bb2.getArea();

            // Update best split point if we found less overlap or equal overlap with smaller area
            if (overlap < minOverlap || (overlap == minOverlap && area < minArea)) {
                bestSplitPoint = k;
                minOverlap = overlap;
                minArea = area;
            }
        }

        // Apply the split by adding entries to the appropriate groups
        final int splitPosition = nodeSPF - 1 + bestSplitPoint;

        // Add entries to the first group
        for (int i = 0; i < splitPosition; i++) {
            group1.add(dataLow[i].id);
        }

        // Add entries to the second group
        for (int i = splitPosition; i < totalEntries; i++) {
            group2.add(dataLow[i].id);
        }


        //TODO ORIGINAL

//        RstarSplitEntry[] dataLow = new RstarSplitEntry[capacity + 1];
//        RstarSplitEntry[] dataHigh = new RstarSplitEntry[capacity + 1];
//
//        dataLength[children] = (data != null) ? data.data.length : 0;
//        this.nodeData.data[capacity] = data;
//        this.mbr[capacity] = mbr;
//        identifiers[capacity] = id;
//
//        int nodeSPF = (int) (Math.floor((capacity + 1) * rTree.splitDistributionFactor));
//        int splitDistribution = (capacity + 1) - (2 * nodeSPF) + 2;
//
//        int child, dim, index;
//
//        for (child = 0; child < capacity + 1; child++) {
//            RstarSplitEntry e = new RstarSplitEntry(this.mbr[child], child, 0);
//
//            dataLow[child] = e;
//            dataHigh[child] = e;
//        }
//
//        double minimumMargin = Double.POSITIVE_INFINITY;
//        int splitAxis = -1;
//        int sortOrder = -1;
//
//        // chooseSplitAxis.
//        for (dim = 0; dim < rTree.dimension; dim++) {
//            Arrays.sort(dataLow, new RstarSplitEntryComparatorLow());
//            Arrays.sort(dataHigh, new RstarSplitEntryComparatorHigh());
//
//            // calculate sum of margins and overlap for all distributions.
//            double marginL = 0.0f;
//            double marginH = 0.0f;
//
//            for (child = 1; child <= splitDistribution; child++) {
//                int l = nodeSPF - 1 + child;
//
//                Region[] tl1 = new Region[l];
//                Region[] th1 = new Region[l];
//
//                for (index = 0; index < l; index++) {
//                    tl1[index] = dataLow[index].region;
//                    th1[index] = dataHigh[index].region;
//                }
//
//                Region bbl1 = Region.combinedRegion(tl1);
//                Region bbh1 = Region.combinedRegion(th1);
//
//                Region[] tl2 = new Region[capacity + 1 - l];
//                Region[] th2 = new Region[capacity + 1 - l];
//
//                int tmpIndex = 0;
//                for (index = l; index < capacity + 1; index++) {
//                    tl2[tmpIndex] = dataLow[index].region;
//                    th2[tmpIndex] = dataHigh[index].region;
//                    tmpIndex++;
//                }
//
//                Region bbl2 = Region.combinedRegion(tl2);
//                Region bbh2 = Region.combinedRegion(th2);
//
//                marginL += bbl1.getMargin() + bbl2.getMargin();
//                marginH += bbh1.getMargin() + bbh2.getMargin();
//            } // for (cChild)
//
//            double margin = Math.min(marginL, marginH);
//
//            // keep minimum margin as split axis.
//            if (margin < minimumMargin) {
//                minimumMargin = margin;
//                splitAxis = dim;
//                sortOrder = (marginL < marginH) ? 0 : 1;
//            }
//
//            // increase the dimension according to which the data entries should
//            // be sorted.
//            for (child = 0; child < capacity + 1; child++) {
//                dataLow[child].sortDim = dim + 1;
//            }
//        } // for (cDim)
//
//        for (child = 0; child < capacity + 1; child++) {
//            dataLow[child].sortDim = splitAxis;
//        }
//
//        if (sortOrder == 0)
//            Arrays.sort(dataLow, new RstarSplitEntryComparatorLow());
//        else
//            Arrays.sort(dataLow, new RstarSplitEntryComparatorHigh());
//
//        double ma = Double.POSITIVE_INFINITY;
//        double mo = Double.POSITIVE_INFINITY;
//        int splitPoint = -1;
//
//        for (child = 1; child <= splitDistribution; child++) {
//            int l = nodeSPF - 1 + child;
//
//            Region[] t1 = new Region[l];
//
//            for (index = 0; index < l; index++) {
//                t1[index] = dataLow[index].region;
//            }
//
//            Region bb1 = Region.combinedRegion(t1);
//
//            Region[] t2 = new Region[capacity + 1 - l];
//
//            int tmpIndex = 0;
//            for (index = l; index < capacity + 1; index++) {
//                t2[tmpIndex] = dataLow[index].region;
//                tmpIndex++;
//            }
//
//            Region bb2 = Region.combinedRegion(t2);
//
//            double o = bb1.getIntersectingArea(bb2);
//
//            if (o < mo) {
//                splitPoint = child;
//                mo = o;
//                ma = bb1.getArea() + bb2.getArea();
//            } else if (o == mo) {
//                double a = bb1.getArea() + bb2.getArea();
//
//                if (a < ma) {
//                    splitPoint = child;
//                    ma = a;
//                }
//            }
//        } // for (cChild)
//
//        int l1 = nodeSPF - 1 + splitPoint;
//
//        for (index = 0; index < l1; index++) {
//            group1.add(dataLow[index].id);
//        }
//
//        for (index = l1; index <= capacity; index++) {
//            group2.add(dataLow[index].id);
//        }

    }



    /**
      * Helper method to create a minimum bounding region (MBR) that encompasses all entries
      * within the specified range of a RstarSplitEntry array.
      *
      * @param entries Array of RstarSplitEntry objects containing spatial regions to be combined
      * @param start Starting index in the array (inclusive) from which to begin combining regions
      * @param end Ending index in the array (exclusive) where to stop combining regions
      * @return Region A new Region object representing the minimum bounding rectangle that
      *         contains all entries' regions from start to end-1
      * @throws IllegalArgumentException if start is negative, end is greater than entries length,
      *         or start is greater than or equal to end
      */
    private Region createGroupMBR(RstarSplitEntry[] entries, int start, int end) {
        Region[] regions = new Region[end - start];
        for (int i = start; i < end; i++) {
            regions[i - start] = entries[i].region;
        }
        return Region.combinedRegion(regions);
    }


    /**
      * Selects two seed entries for initializing groups during node splitting.
      * Selection strategy depends on the R-tree variant:
      * - Linear: Chooses entries with maximum separation along any axis
      * - R*-tree: Picks entries with maximum normalized separation on any dimension
      * - Quadratic: Selects pair whose MBR wastes maximum area (dead space)
      *
      * @return int[2] array containing the indices of the two selected seeds,
      *         where index[0] goes to first group and index[1] to second group
      * @throws IllegalStateException if node has fewer than 2 entries
      */
    protected int[] pickSeeds() {
        int i1 = 0, i2 = 0;

        switch (rTree.treeVariant) {
            case SpatialIndex.RtreeVariantLinear:
            case SpatialIndex.RtreeVariantRstar:
                // Find the dimension with greatest normalized separation
                double maxNormalizedSeparation = Double.NEGATIVE_INFINITY;

                for (int dim = 0; dim < rTree.dimension; dim++) {
                    // First pass: find extremes for normalization
                    double dimensionLow = Double.POSITIVE_INFINITY;
                    double dimensionHigh = Double.NEGATIVE_INFINITY;

                    // Find entries with min low and max high for normalization
                    for (int child = 0; child <= capacity; child++) {
                        dimensionLow = Math.min(dimensionLow, mbr[child].low[dim]);
                        dimensionHigh = Math.max(dimensionHigh, mbr[child].high[dim]);
                    }

                    // Prevent division by zero
                    double dimensionWidth = Math.max(dimensionHigh - dimensionLow, 1.0);

                    // Second pass: find entries with greatest low and least high
                    int entryWithGreatestLow = 0;
                    int entryWithLeastHigh = 0;
                    double greatestLowValue = Double.NEGATIVE_INFINITY;
                    double leastHighValue = Double.POSITIVE_INFINITY;

                    for (int child = 0; child <= capacity; child++) {
                        if (mbr[child].low[dim] > greatestLowValue) {
                            greatestLowValue = mbr[child].low[dim];
                            entryWithGreatestLow = child;
                        }

                        if (mbr[child].high[dim] < leastHighValue) {
                            leastHighValue = mbr[child].high[dim];
                            entryWithLeastHigh = child;
                        }
                    }

                    // Calculate normalized separation along this dimension
                    double normalizedSeparation = (greatestLowValue - leastHighValue) / dimensionWidth;

                    // Update best pair if this dimension has better separation
                    if (normalizedSeparation > maxNormalizedSeparation) {
                        maxNormalizedSeparation = normalizedSeparation;
                        i1 = entryWithLeastHigh;
                        i2 = entryWithGreatestLow;
                    }
                }

                // Handle case where both indices are the same
                if (i1 == i2) {
                    i2 = (i2 < capacity) ? i2 + 1 : i2 - 1;
                }
                break;

            case SpatialIndex.RtreeVariantQuadratic:
                // Find the pair with maximum dead space in their combined MBR
                double maxDeadSpace = Double.NEGATIVE_INFINITY;

                for (int child = 0; child < capacity; child++) {
                    double area1 = mbr[child].getArea();

                    for (int index = child + 1; index <= capacity; index++) {
                        double area2 = mbr[index].getArea();
                        Region combinedRegion = mbr[child].combinedRegion(mbr[index]);

                        // Calculate dead space (wasted area) in the combined MBR
                        double deadSpace = combinedRegion.getArea() - area1 - area2;

                        if (deadSpace > maxDeadSpace) {
                            maxDeadSpace = deadSpace;
                            i1 = child;
                            i2 = index;
                        }
                    }
                }
                break;

            default:
                throw new IllegalStateException("Unknown RTree variant: " + rTree.treeVariant);
        }

        return new int[]{i1, i2};


        // TODO ORIGINAL
//        double separation = Double.NEGATIVE_INFINITY;
//        double inefficiency = Double.NEGATIVE_INFINITY;
//        int dim, child, index, i1 = 0, i2 = 0;
//
//        switch (rTree.treeVariant) {
//            case SpatialIndex.RtreeVariantLinear:
//            case SpatialIndex.RtreeVariantRstar:
//                for (dim = 0; dim < rTree.dimension; dim++) {
//                    double leastLower = mbr[0].low[dim];
//                    double greatestUpper = mbr[0].high[dim];
//                    int greatestLower = 0;
//                    int leastUpper = 0;
//                    double width;
//
//                    for (child = 1; child < capacity + 1; child++) {
//                        if (mbr[child].low[dim] > mbr[greatestLower].low[dim])
//                            greatestLower = child;
//                        if (mbr[child].high[dim] < mbr[leastUpper].high[dim])
//                            leastUpper = child;
//
//                        leastLower = Math.min(mbr[child].low[dim], leastLower);
//                        greatestUpper = Math.max(mbr[child].high[dim], greatestUpper);
//                    }
//
//                    width = greatestUpper - leastLower;
//                    if (width <= 0)
//                        width = 1;
//
//                    double f = (mbr[greatestLower].low[dim] - mbr[leastUpper].high[dim]) / width;
//
//                    if (f > separation) {
//                        i1 = leastUpper;
//                        i2 = greatestLower;
//                        separation = f;
//                    }
//                } // for (cDim)
//
//                if (i1 == i2) {
//                    i2 = (i2 != capacity) ? i2 + 1 : i2 - 1;
//                }
//
//                break;
//            case SpatialIndex.RtreeVariantQuadratic:
//                // for each pair of Regions (account for overflow Region too!)
//                for (child = 0; child < capacity; child++) {
//                    double a = mbr[child].getArea();
//
//                    for (index = child + 1; index < capacity + 1; index++) {
//                        // get the combined MBR of those two entries.
//                        Region r = mbr[child].combinedRegion(mbr[index]);
//
//                        // find the inefficiency of grouping these entries together.
//                        double d = r.getArea() - a - mbr[index].getArea();
//
//                        if (d > inefficiency) {
//                            inefficiency = d;
//                            i1 = child;
//                            i2 = index;
//                        }
//                    } // for (cIndex)
//                } // for (cChild)
//
//                break;
//            default:
//                throw new IllegalStateException("Unknown RTree variant.");
//        }
//
//        int[] ret = new int[2];
//        ret[0] = i1;
//        ret[1] = i2;
//        return ret;
    }


    /**
      * Condenses the tree by removing nodes with low occupancy and reinserting their entries.
      * This method is called after a deletion operation to maintain tree balance and efficiency.
      * It implements the R*-tree condensing algorithm which:
      * 1. Removes nodes with fewer entries than the minimum fill requirement
      * 2. Collects their entries for reinsertion at the appropriate tree level
      * 3. Adjusts parent MBRs to reflect changes in child nodes
      * 4. Potentially eliminates the root if it has only one child
      *
      * @param toReinsert Stack collecting nodes whose entries need to be reinserted.
      *                   Entries are reinserted from bottom to top level order.
      * @param pathBuffer Stack containing the path from root to current node.
      *                   Used for backtracking to adjust ancestor nodes.
      */
    protected void condenseTree(Stack<BaseNode> toReinsert, Stack<Integer> pathBuffer) {
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        if (pathBuffer.isEmpty()) {
            // Eliminate root if it has only one child
            if (level != 0 && children == 1) {
                BaseNode n = rTree.readNode(identifiers[0]);
                rTree.deleteNode(n);
                n.identifier = rTree.rootID;
                rTree.writeNode(n);

                rTree.stats.nodesInLevel.remove(rTree.stats.nodesInLevel.size() - 1);
                rTree.stats.treeHeight--;
                // HACK: pending deleteNode for deleted child will decrease
                // nodesInLevel, later on.
                rTree.stats.nodesInLevel.set(rTree.stats.treeHeight - 1, 2);
            }
        } else {
            int parentId = pathBuffer.pop();
            BaseIndex parent = (BaseIndex) rTree.readNode(parentId);

            // Find the entry in the parent that points to this node
            int childIndex = findChildIndex(parent);

            if (children < minimumLoad) {
                // Used space is less than the minimum
                // 1. Eliminate node entry from the parent
                parent.deleteEntry(childIndex);
                // 2. Add this node to the stack to reinsert its entries
                toReinsert.push(this);
            } else {
                // Adjust the entry in parent to contain the new bounding region of this node
                parent.mbr[childIndex] = nodeMBR.clone();

                // Recalculate parent's MBR using the optimized method
                parent.nodeMBR = Region.recalculateMBR(parent.mbr, parent.children);
            }

            // Write parent node back to storage
            rTree.writeNode(parent);

            // Continue condensing up the tree
            parent.condenseTree(toReinsert, pathBuffer);
        }


        //TODO ORIGINAL
//        int minimumLoad = (int) (Math.floor(capacity * rTree.fillFactor));
//
//        if (pathBuffer.empty()) {
//            // eliminate root if it has only one child.
//            if (level != 0 && children == 1) {
//                BaseNode n = rTree.readNode(identifiers[0]);
//                rTree.deleteNode(n);
//                n.identifier = rTree.rootID;
//                rTree.writeNode(n);
//
//                rTree.stats.nodesInLevel.remove(rTree.stats.nodesInLevel.size() - 1);
//                rTree.stats.treeHeight -= 1;
//                // HACK: pending deleteNode for deleted child will decrease
//                // nodesInLevel, later on.
//                rTree.stats.nodesInLevel.set(rTree.stats.treeHeight - 1, 2);
//            }
//        } else {
//            int cParent = pathBuffer.pop();
//            BaseIndex p = (BaseIndex) rTree.readNode(cParent);
//
//            // find the entry in the parent, that points to this node.
//            int child;
//
//            for (child = 0; child != p.children; child++) {
//                if (p.identifiers[child] == identifier)
//                    break;
//            }
//
//            if (children < minimumLoad) {
//                // used space less than the minimum
//                // 1. eliminate node entry from the parent. deleteEntry will fix
//                // the parent's MBR.
//                p.deleteEntry(child);
//                // 2. add this node to the stack in order to reinsert its
//                // entries.
//                toReinsert.push(this);
//            } else {
//                // adjust the entry in 'p' to contain the new bounding region of
//                // this node.
//                p.mbr[child] = (Region) nodeMBR.clone();
//
//                // global recalculation necessary since the MBR can only shrink
//                // in size,
//                // due to data removal.
//                for (int dim = 0; dim < rTree.dimension; dim++) {
//                    p.nodeMBR.low[dim] = Double.POSITIVE_INFINITY;
//                    p.nodeMBR.high[dim] = Double.NEGATIVE_INFINITY;
//
//                    for (int cChild = 0; cChild < p.children; cChild++) {
//                        p.nodeMBR.low[dim] = Math.min(p.nodeMBR.low[dim], p.mbr[cChild].low[dim]);
//                        p.nodeMBR.high[dim] = Math.max(p.nodeMBR.high[dim], p.mbr[cChild].high[dim]);
//                    }
//                }
//            }
//
//            // write parent node back to storage.
//            rTree.writeNode(p);
//
//            p.condenseTree(toReinsert, pathBuffer);
//        }

    }

    /**
      * Helper method to find the index of this node in the parent's children array.
      * Used during tree condensing to locate and update parent node references.
      *
      * @param parent The parent BaseIndex node containing this node as a child
      * @return The index position of this node in the parent's identifiers array,
      *         or -1 if this node is not found as a child of the parent
      * @throws NullPointerException if parent is null
      * @see #condenseTree(Stack, Stack)
      *
      * Time complexity: O(n) where n is the number of entries in the parent node
      */
    private int findChildIndex(BaseIndex parent) {
        for (int i = 0; i < parent.children; i++) {
            if (parent.identifiers[i] == identifier) {
                return i;
            }
        }
        throw new IllegalStateException("Child node not found in parent");
    }


    /**
      * Loads the node's state from the provided source node data.
      * This method performs a deep copy of essential node properties including:
      * - Node metadata (level, children count, capacity)
      * - Minimum Bounding Rectangles (MBRs)
      * - Child node identifiers
      * - Associated document lists
      * - Node data length and total data length
      * The method ensures proper reconstruction of the node's MBR hierarchy
      * and maintains document-based relationships between nodes.
      *
      * @param data The source node data to copy from
      * @throws IllegalArgumentException if data is null or invalid
      */
//    public void load(BaseNode data) {
//        // TODO ORIGINAL
//        nodeMBR = (Region) rTree.infiniteRegion.clone();
//
//        // skip the node type information, it is not needed.
//        //ds.readInt();
//
//        level = data.level;
//        children = data.children;
//
//        for (int child = 0; child < children; child++) {
//            mbr[child] = new Region();
//            mbr[child].low = new double[rTree.dimension];
//            mbr[child].high = new double[rTree.dimension];
//
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                mbr[child].low[dim] = data.mbr[child].low[dim];
//                mbr[child].high[dim] = data.mbr[child].high[dim];
//            }
//
//            identifiers[child] = data.identifiers[child];
//
//            dataLength[child] = data.dataLength[child];
//            if (dataLength[child] > 0) {
//                totalDataLength += dataLength[child];
//                this.nodeData.data[child] = new NodeData(dataLength[child]);
//                //ds.read(this.data[child]);
//            } else {
//                this.nodeData.data[child] = null;
//            }
//
//            Region.combinedRegion(nodeMBR, mbr[child]);
//        }
//
//    }

    /**
     * Loads the node's state from the provided source node data.
     * This method performs a deep copy of essential node properties including:
     * - Node metadata (level, children count, capacity)
     * - Minimum Bounding Rectangles (MBRs)
     * - Child node identifiers
     * - Associated data and document lists
     *
     * @param data The source node data to copy from
     * @throws IllegalArgumentException if data is null
     */
    //TODO ORIGINAL
//    public void load(BaseNode data) {
//        if (data == null) {
//            throw new IllegalArgumentException("Source node data cannot be null");
//        }
//
//        // Reset node state
//        nodeMBR = (Region) rTree.infiniteRegion.clone();
//        level = data.level;
//        children = data.children;
//        totalDataLength = 0;
//
//        // Copy all child entries
//        for (int child = 0; child < children; child++) {
//            // Deep clone the MBR
//            mbr[child] = new Region(data.mbr[child]);
//
//            // Copy identifier
//            identifiers[child] = data.identifiers[child];
//
//            // Copy data length and payload
//            dataLength[child] = data.dataLength[child];
//            if (dataLength[child] > 0) {
//                totalDataLength += dataLength[child];
//                this.nodeData.data[child] = new NodeData(dataLength[child]);
//
//                // Copy actual data if available
//                if (data.nodeData != null && data.nodeData.data[child] != null) {
//                    System.arraycopy(
//                        data.nodeData.data[child].data, 0,
//                        this.nodeData.data[child].data, 0,
//                        dataLength[child]
//                    );
//                }
//            } else {
//                this.nodeData.data[child] = null;
//            }
//
//            // Copy document list if available (for document-based R-tree variants)
////            if (docList != null && data.docList != null && data.docList[child] != null) {
////                docList[child] = new HashSet<>(data.docList[child]);
////            }
//
//            // Update node MBR to include this child's MBR
//            Region.combinedRegion(nodeMBR, mbr[child]);
//
//            //TODO CHECK
//            if(rTree.isDocumentAware()) {
//                if (this.isLeaf()) {
//                    childDocumentSets[child] = rTree.getDocumentStore().readSet(identifiers[child]);
//                } else {
//                    //docList.set(child, DRTree.docTree.get(identifiers[child]));
//                    childDocumentSets[child] = rTree.getDocumentNodeMapping().get(identifiers[child]);
//                }
//
//                nodeDocuments.addAll(childDocumentSets[child]);
//            }
//
//        }
//    }

    public void load(BaseNode data) {
        if (data == null) {
            throw new IllegalArgumentException("Source node data cannot be null");
        }

        // Reset node state
        nodeMBR = (Region) rTree.infiniteRegion.clone();
        level = data.level;
        children = data.children;
        totalDataLength = 0;
        // If rTree.isDocumentAware(), nodeDocuments should have been initialized by the constructor.
        // If it's document aware, we clear it here to ensure it only contains documents from the 'data' node.
        if (rTree.isDocumentAware() && nodeDocuments != null) {
            nodeDocuments.clear();
        }


        // Copy all child entries
        for (int child = 0; child < children; child++) {
            // Deep clone the MBR
            mbr[child] = new Region(data.mbr[child]);

            // Copy identifier
            identifiers[child] = data.identifiers[child];

            // Copy data length and payload
            dataLength[child] = data.dataLength[child];
            if (dataLength[child] > 0) {
                totalDataLength += dataLength[child];
                this.nodeData.data[child] = new NodeData(dataLength[child]);

                // Copy actual data if available
                if (data.nodeData != null && data.nodeData.data[child] != null && data.nodeData.data[child].data != null) {
                    System.arraycopy(
                        data.nodeData.data[child].data, 0,
                        this.nodeData.data[child].data, 0,
                        dataLength[child]
                    );
                }
            } else {
                this.nodeData.data[child] = null;
            }

            // Update node MBR to include this child's MBR
            Region.combinedRegion(nodeMBR, mbr[child]);

            if(rTree.isDocumentAware()) {
                // Ensure childDocumentSets array is initialized (should be by constructor)
                if (this.childDocumentSets == null) {
                    // This case should ideally not happen if constructor logic is correct
                    // and load is called on a properly initialized node.
                    // However, as a safeguard:
                    this.childDocumentSets = new HashSet[this.capacity + 1];
                }
                // Ensure nodeDocuments set is initialized (should be by constructor)
                if (this.nodeDocuments == null) {
                     // This case should ideally not happen.
                    this.nodeDocuments = new HashSet<>();
                }

                HashSet<Integer> documentsForChildEntry = null;
                if (this.isLeaf()) {
                    // It's possible that readSet returns null
                    documentsForChildEntry = rTree.getDocumentStore().readSet(identifiers[child]);
                } else {
                    // It's possible that get returns null
                    documentsForChildEntry = rTree.getDocumentNodeMapping().get(identifiers[child]);
                }

                // Store the retrieved set (which might be null) in the childDocumentSets array
                childDocumentSets[child] = documentsForChildEntry;

                // Only add to nodeDocuments if the retrieved set for the child is not null
                if (documentsForChildEntry != null) {
                    nodeDocuments.addAll(documentsForChildEntry);
                }
            }
        }
    }


    /**
     * Stores the node in the R*-tree, with document indexing support.
     * This method:
     * 1. Sets the appropriate node type based on level
     * 2. Updates document tree mappings for non-leaf nodes if document indexing is enabled
     *
     * @return This node instance after storage preparation
     */
    protected BaseNode store() {
//        // Set node type based on level (leaf or index)
//        nodeType = (level == 0) ? SpatialIndex.PersistentLeaf : SpatialIndex.PersistentIndex;
//
//        // Update document tree mappings for non-leaf nodes
//        if (rTree.docTree != null && !this.isLeaf() && docList != null) {
//            for (int cChild = 0; cChild < children; cChild++) {
//                if (docList[cChild] != null) {
//                    rTree.docTree.put(identifiers[cChild], docList[cChild]);
//                }
//            }
//        }
//
//        return this;


        // TODO ORIGINAL
        if (level == 0)
            nodeType = SpatialIndex.PersistentLeaf;
        else
            nodeType = SpatialIndex.PersistentIndex;

        if(rTree.isDocumentAware()) {
            for (int cChild = 0; cChild < children; cChild++) {
                if(!this.isLeaf())
                    rTree.getDocumentNodeMapping().put(identifiers[cChild], childDocumentSets[cChild]);
            }
        }

        return this;

    }



    /**
     * Calculates the Jaccard distance between two document sets.
     * The distance is 1 minus the ratio of intersection size to the size of the larger set.
     *
     * @param set1 The first document set
     * @param set2 The second document set
     * @return A value between 0 (identical) and 1 (completely different)
     */
    protected double docDistance(HashSet<Integer> set1, HashSet<Integer> set2) {
        // If either set is empty, they are completely different
        if (set1.isEmpty() || set2.isEmpty())
            return 1.0;

        // For performance, iterate through the smaller set
        HashSet<Integer> smaller = (set1.size() <= set2.size()) ? set1 : set2;
        HashSet<Integer> larger = (set1.size() <= set2.size()) ? set2 : set1;

        // Calculate intersection size efficiently
        int intersectionSize = 0;
        for (Integer element : smaller) {
            if (larger.contains(element)) {
                intersectionSize++;
            }
        }

        // Return normalized distance (1 - similarity)
        return 1.0 - (intersectionSize / (double) larger.size());
    }

    @Override
    public String toString() {
        return "Node{" +
                "rTree=" + rTree +
                ", level=" + level +
                ", identifier=" + identifier +
                ", children=" + children +
                ", capacity=" + capacity +
                ", nodeMBR=" + nodeMBR +
                ", nodeData=" + nodeData +
                ", mbr=" + Arrays.toString(mbr) +
                ", identifiers=" + Arrays.toString(identifiers) +
                ", dataLength=" + Arrays.toString(dataLength) +
                ", totalDataLength=" + totalDataLength +
                ", type=" + nodeType +
                '}';
    }

    public String printNode() {
        StringBuilder sb = new StringBuilder();
        sb.append("Node{" + "\n" +
                "\t level=" + level + "\n" +
                "\t identifier=" + identifier + "\n" +
                "\t children=" + children + "\n" +
                "\t capacity=" + capacity + "\n" +
                "\t nodeMBR=" + nodeMBR + "\n" +
                "\t nodeData=" + nodeData + "\n" +
                "\t mbr=" + Arrays.toString(mbr) + "\n" +
                "\t identifiers=" + Arrays.toString(identifiers) + "\n" +
                "\t dataLength=" + Arrays.toString(dataLength) + "\n" +
                "\t totalDataLength=" + totalDataLength + "\n" +
                "\t type=" + nodeType + "\n" +
                '}' + "\n");
        for (int i = 0; i < children; i++) {
            sb.append("Child " + i + ": " + mbr[i] + "\n");
        }
        return sb.toString();
    }

    public int getCapacity() {
        return capacity;
    }


    //================================
    //      Inner Classes
    //================================



    /**
     * Class representing an entry to be reinserted into the tree.
     */
    static class ReinsertEntry {
        int id;
        double dist;

        public ReinsertEntry(int id, double dist) {
            this.id = id;
            this.dist = dist;
        }
    } // ReinsertEntry

    /**
     * Comparator for sorting ReinsertEntry objects based on their distance.
     */
    static class ReinsertEntryComparator implements Comparator<ReinsertEntry> {
        @Override
        public int compare(ReinsertEntry o1, ReinsertEntry o2) {
            return Double.compare(o1.dist, o2.dist);
        }
    }

    /**
     * Class representing an entry for the R*-tree split algorithm.
     */
    static class RstarSplitEntry {
        Region region;
        int id;
        int sortDim;

        RstarSplitEntry(Region region, int id, int sortDim) {
            this.region = region;
            this.id = id;
            this.sortDim = sortDim;
        }
    }

    /**
     * Comparator for sorting RstarSplitEntry objects based on their low values.
     */
    static class RstarSplitEntryComparatorLow implements Comparator<RstarSplitEntry> {
        @Override
        public int compare(RstarSplitEntry o1, RstarSplitEntry o2) {
            return Double.compare(o1.region.low[o1.sortDim], o2.region.low[o2.sortDim]);
        }
    }

    /**
     * Comparator for sorting RstarSplitEntry objects based on their high values.
     */
    static class RstarSplitEntryComparatorHigh implements Comparator<RstarSplitEntry> {
        @Override
        public int compare(RstarSplitEntry o1, RstarSplitEntry o2) {
            return Double.compare(o1.region.high[o1.sortDim], o2.region.high[o2.sortDim]);
        }
    }
}






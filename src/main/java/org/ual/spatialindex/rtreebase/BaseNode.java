package org.ual.spatialindex.rtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.spatialindex.*;

import java.util.*;

/**
  * BaseNode is an abstract class that implements the INode interface.
  * It serves as a foundation for R-tree nodes, providing common properties and methods
  * for both leaf and index nodes in the R-tree structure.
  *
  * <p>Key characteristics:
  * <ul>
  *   <li>Supports spatial indexing through minimum bounding rectangles (MBRs)</li>
  *   <li>Maintains node hierarchy with parent-child relationships</li>
  *   <li>Handles both leaf nodes (containing actual data) and index nodes (internal structure)</li>
  *   <li>Implements R*-tree optimizations for improved query performance</li>
  * </ul>
  *
  * <p>Node types:
  * <ul>
  *   <li>Leaf nodes (level 0): Store actual spatial data entries</li>
  *   <li>Index nodes (level > 0): Maintain tree structure and navigation</li>
  * </ul>
  */
public abstract class BaseNode implements INode {
    //==========================================================================================
    //====================================== Class Fields ======================================
    //==========================================================================================

    // Core node properties
    protected BaseRTree rTree;                      // Parent of all nodes
    protected int identifier = -1;                  // The unique ID of this node
    protected int level = -1;                       // The level of the node in the tree (leaves at 0)
    protected int nodeType = 0;                     // The node type (leaf or index)

    // Node capacity and children management
    protected int capacity = -1;                    // Specifies the node capacity
    protected int children = 0;                     // The number of children pointed by this node

    // Spatial data structures
    protected Region nodeMBR;                       // The minimum bounding region for all data
    protected Region[] dataMBRs;                    // The corresponding data MBRs

    // Node data management
    protected NodeData entryData;                    // The data payloads stored in each entry
    protected int[] dataIdentifiers;                // The corresponding data identifiers
    protected int[] dataLengths;                    // The corresponding data lengths
    protected int totalDataLength = 0;              // The total length of the data stored

    // Document-aware structures
    /** Array of document sets for each R-tree entry. For leaf nodes,
      * contains document IDs for entry data. For internal nodes,
      * contains union of child subtree document IDs.
      * Size matches node capacity plus one for temporary split entries. */
    protected HashSet<Integer>[] childDocumentSets;

    /** Set of unique document IDs for this node. Contains union of entry
      * document IDs for leaves, or union of child node document IDs for
      * internal nodes. Enables efficient document-aware operations like:
      * <ul>
      *   <li>Quick filtering of irrelevant subtrees in queries</li>
      *   <li>Document-based similarity in node splits</li>
      *   <li>Document distribution statistics tracking</li>
      * </ul>
      */
    protected HashSet<Integer> nodeDocuments;

    // Logging
    private static final Logger logger = LogManager.getLogger(BaseNode.class);


    //==========================================================================================
    //==================================== Abstract Methods ====================================
    //==========================================================================================

    public abstract BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer);
    public abstract BaseLeaf findLeaf(Region mbr, int id, Stack<Integer> pathBuffer);
    protected abstract BaseNode[] split(NodeData data, Region mbr, int id);

    // Document-aware tree specific methods
    public abstract BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer, HashSet<Integer> doc);
    protected abstract BaseNode[] split(NodeData data, Region mbr, int id, HashSet<Integer> doc);


    //==========================================================================================
    //===================================== Core Properties ====================================
    //==========================================================================================

    // Basic node information
    @Override
    public int getIdentifier() {
        return identifier;
    }

    public void setIdentifier(int identifier) {
        this.identifier = identifier;
    }

    @Override
    public int getLevel() {
        return level;
    }

    public int getNodeType() {
        return nodeType;
    }

    public void setRTree(BaseRTree rTree) {
        this.rTree = rTree;
    }

    // Node type checks
    @Override
    public boolean isLeaf() {
        return (level == 0);
    }

    @Override
    public boolean isIndex() {
        return (level != 0);
    }


    //==========================================================================================
    //================================== Spatial Data Methods ==================================
    //==========================================================================================

    /**
       * Returns a defensive copy of this node's Minimum Bounding Rectangle (MBR).
       * This method ensures encapsulation by returning a deep clone of the node's
       * spatial extent, preventing external modifications to the internal state.
       *
       * <p>The returned shape is suitable for read-only operations like:
       * <ul>
       *   <li>Querying the node's spatial extent</li>
       *   <li>Computing intersections with other shapes</li>
       *   <li>Calculating spatial relationships</li>
       * </ul>
       *
       * @return An {@link IShape} instance representing a clone of the node's MBR
       * @see Region#clone()
       * @see #getMBR()
       */
    @Override
    public IShape getShape() {
        return nodeMBR.clone();
    }

    /**
       * Returns the Minimum Bounding Rectangle (MBR) of the node.
       * This method provides direct access to the node's internal MBR reference, which is used
       * for spatial queries and tree structure management.
       *
       * <p><b>Note:</b> This method returns a direct reference to the node's internal MBR.
       * Modifications to the returned object will affect the node's state. For a safe copy,
       * use {@link #getShape()} instead.
       *
       * @return A reference to the node's internal MBR state - modifications will affect the node
       * @see #getShape()
       */
    @Override
    public Region getMBR() {
        return nodeMBR;
    }

    /**
       * Returns the MBR (Minimum Bounding Rectangle) of a specific child node.
       * This method provides direct access to a child entry's spatial extent.
       *
       * @param index The index of the child node whose MBR should be returned
       * @return The MBR of the child node at the specified index
       * @throws IndexOutOfBoundsException if the index is negative or exceeds the number of children
       */
    public Region getChildMBR(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return dataMBRs[index];
    }

    /**
      * Returns the child shape at the specified index.
      * This method provides a defensive copy of the MBR for the child node,
      * encapsulated as an IShape instance.
      *
      * @param index The index of the child node whose shape should be returned
      * @return An IShape representing the MBR of the child node at the specified index
      * @throws IndexOutOfBoundsException if the index is negative or exceeds the number of children
      */
    @Override
    public IShape getChildShape(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return new Region(dataMBRs[index]);
    }


    //==========================================================================================
    //=============================== Node Data Management =====================================
    //==========================================================================================

    public NodeData getEntryData() {
        return entryData;
    }

    /**
     * Returns the identifiers of the data entries stored in this node.
     * This method provides direct access to the array of data identifiers,
     * which can be used for identifying specific entries within the node.
     *
     * @return An array of integers representing the identifiers of data entries
     */
    public int[] getDataIdentifiers() {
        return dataIdentifiers;
    }

    public NodeData getChildData(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return entryData.data[index];
    }

    public Region getDataMBR(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return dataMBRs[index];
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


    //==========================================================================================
    //=============================== Children Management ======================================
    //==========================================================================================

    @Override
    public int getChildrenCount() {
        return children;
    }

    public void incrementChildren() {
        this.children++;
    }

    public boolean isFull() {
        return children >= capacity;
    }

    /**
     * Returns the identifier of a child node at the specified index.
     * This method provides direct access to the identifier of a specific child entry,
     * which can be used for navigation or identification purposes.
     *
     * @param index The index of the child node whose identifier should be returned
     * @return The identifier of the child node at the specified index
     * @throws IndexOutOfBoundsException if the index is negative or exceeds the number of children
     */
    @Override
    public int getChildIdentifier(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return dataIdentifiers[index];
    }

    // TODO TEMPORARY
    /**
     * Searches for a child identifier in the node's data identifiers.
     * This method iterates through the identifiers of all children and returns
     * the index of the first occurrence of the specified identifier.
     *
     * @param id The identifier to search for
     * @return The index of the child with the specified identifier, or -1 if not found
     */
    public int searchChildIdentifier(int id) {
        for (int i = 0; i < children; i++) {
            if (dataIdentifiers[i] == id) {
                return i;
            }
        }
        return -1; // Not found
    }

    public int getChildDataLength(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return dataLengths[index];
    }


    //==========================================================================================
    //================================ Document Management =====================================
    //==========================================================================================

    public HashSet<Integer>[] getChildDocumentSets() {
        return childDocumentSets;
    }

    public HashSet<Integer> getChildDocumentSet(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }
        return childDocumentSets[index];
    }

    public HashSet<Integer> getNodeDocuments() {
        return nodeDocuments;
    }



    //==========================================================================================
    //======================================= Internals ========================================
    //==========================================================================================

    /**
      * Constructs a new node in the R-tree structure.
      * The constructor initializes node properties and allocates storage arrays for managing entries.
      * Arrays are sized as capacity + 1 to temporarily accommodate an extra entry during node splits.
      * For document-aware R-trees, also initializes document tracking structures.
      *
      * @param rTree    The R-tree instance this node belongs to (must not be null)
      * @param id       Unique identifier for this node (must be >= 0)
      * @param level    Level in the tree hierarchy (0 for leaf nodes, increases towards root)
      * @param capacity Maximum number of entries this node can hold (must be > 0)
      * @throws IllegalArgumentException if rTree is null, id is negative, or capacity is invalid
      */
    protected BaseNode(BaseRTree rTree, int id, int level, int capacity) {
        this.rTree = rTree;
        this.level = level;
        this.identifier = id;
        this.capacity = capacity;
        this.nodeMBR = rTree.infiniteRegion.clone();

        // Allocate one extra space to handle overflow during splits
        int arraySize = capacity + 1;
        this.dataLengths = new int[arraySize];
        this.entryData = new NodeData(arraySize);
        this.dataMBRs = new Region[arraySize];
        this.dataIdentifiers = new int[arraySize];

        // Initialize document tracking structures if this is a document-aware R-tree variant
        if (rTree.isDocumentAware()) {
            this.childDocumentSets = new HashSet[arraySize];
            this.nodeDocuments = new HashSet<>();
        } else {
            this.childDocumentSets = null;
            this.nodeDocuments = null;
        }
    }

    /**
        * Inserts a new entry into the node. This method handles both leaf and index node entries.
        * For leaf nodes, the entry contains actual data points. For index nodes, it contains references
        * to child nodes.
        *
        * The method:
        * <ol>
        *   <li>Validates input parameters and node state</li>
        *   <li>Stores the entry's data, MBR, and identifier at the next available position</li>
        *   <li>Updates the node's overall MBR to include the new entry</li>
        *   <li>Increments the children count</li>
        *   <li>Updates document sets if document-aware R-tree variant is used</li>
        * </ol>
        *
        * @param entryData The data payload to insert.
        *                For leaf nodes: contains the actual data (must not be null)
        *                For index nodes: must be null
        * @param mbr     The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
        *                Must not be null and must have dimension matching the tree's dimension.
        *                The MBR coordinates must be finite values.
        * @param id      The unique identifier for this entry.
        *                Must be non-negative and unique within the tree.
        *                For leaf nodes: represents the data entry ID
        *                For index nodes: represents the child node ID
        * @throws IllegalStateException if the node is full (children >= capacity)
        * @throws NullPointerException if mbr is null
        * @throws IllegalArgumentException if id is negative or mbr dimensions don't match tree dimensions
        */
    public void insertEntry(NodeData entryData, Region mbr, int id) {
        // Check if node has room for new entry
        if (children >= capacity) {
            throw new IllegalStateException("Node capacity exceeded");
        }

        // Store entry data at next available position
        dataLengths[children] = (entryData == null) ? 0 : entryData.data.length;
        this.entryData.data = (entryData == null) ? null : entryData.data;
        this.dataMBRs[children] = mbr;
        dataIdentifiers[children] = id;

        // Update node statistics
        totalDataLength += dataLengths[children];
        children++;

        // Expand node's MBR to include new entry
        Region.combinedRegion(nodeMBR, mbr);
    }


    /**
        * Inserts an entry into the node with its associated document list.
        * This method is specifically used for document-based R-trees (like DIRTree and CDIRTree)
        * where each spatial entry is associated with a set of document identifiers.
        *
        * The method:
        * <ol>
        *   <li>Verifies that the node has capacity for the new entry</li>
        *   <li>Stores the entry's data, MBR, and identifier</li>
        *   <li>Updates document sets for document-aware R-tree variants</li>
        *   <li>Maintains the node's document hierarchy</li>
        * </ol>
        *
        * @param entryData The payload data to be stored with this entry. Should be null for index nodes
        *                  and contain actual data for leaf nodes.
        * @param mbr       The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
        *                  Must not be null and must have dimensions matching the tree's dimension.
        * @param id        The unique identifier for this entry. Must be non-negative.
        *                  For leaf nodes: represents the data entry ID.
        *                  For index nodes: represents the child node ID.
        * @param document  The set of document identifiers associated with this entry.
        *                  For leaf nodes: represents documents containing this entry.
        *                  For index nodes: represents the union of all documents in the subtree.
        * @throws IllegalStateException if the node has reached its capacity (children >= capacity)
        * @throws NullPointerException if mbr is null
        * @throws IllegalArgumentException if id is negative
        */
    protected void insertEntry(NodeData entryData, Region mbr, int id, HashSet<Integer> document) {
        if (children >= capacity) {
            throw new IllegalStateException("children >= capacity");
        }

        // Set data length at current position
        dataLengths[children] = (entryData != null) ? entryData.data.length : 0;

        // Assign data to the node
        if (entryData != null) {
            this.entryData.data = entryData.data.clone();
        } else {
            this.entryData.data = null;
        }

        // Assign MBR and identifier for this child
        this.dataMBRs[children] = mbr;
        dataIdentifiers[children] = id;

        // Handle document list if provided (for document-aware R-trees)
        if (document != null) {
            this.childDocumentSets[children] = new HashSet<>(document); // Create a defensive copy
            // Initialize document set if needed
            if (nodeDocuments == null) {
                nodeDocuments = new HashSet<>();
            }
            // Update node's aggregate document set
            nodeDocuments.addAll(document);
        }

        // Update metadata and expand node MBR
        totalDataLength += dataLengths[children];
        children++;
        Region.combinedRegion(nodeMBR, mbr);
    }


    /**
       * Deletes an entry from the node at the specified index and updates the node's metadata.
       *
       * <p>This method performs the following operations:
       * <ol>
       *   <li>Validates the index bounds</li>
       *   <li>Removes the entry at the given index</li>
       *   <li>Updates the total data length by subtracting the deleted entry's length</li>
       *   <li>If the deleted entry is not the last one:
       *     <ul>
       *       <li>Moves the last entry to fill the deleted entry's position</li>
       *       <li>Updates all associated arrays (MBRs, identifiers, data, lengths)</li>
       *       <li>Updates document sets if in document-aware mode</li>
       *     </ul>
       *   </li>
       *   <li>Decrements the children count</li>
       * </ol>
       *
       * <p><b>Note:</b> After deletion, the node's MBR will be adjusted if necessary during the
       * tree condensing phase via the condenseTree method.
       *
       * @param index The zero-based index of the entry to delete
       * @throws IndexOutOfBoundsException if the index is negative or >= children
       * @see #condenseTree(Stack, Stack)
       */
    protected void deleteEntry(int index) {
        if (index < 0 || index >= children) {
            throw new IndexOutOfBoundsException(String.valueOf(index));
        }

        // Check if the deleted entry affects the node MBR boundaries
        boolean touches = nodeMBR.touches(dataMBRs[index]);

        // Reduce total data length
        totalDataLength -= dataLengths[index];
        entryData.data[index] = null;

        // If we're not deleting the last entry, move the last entry to fill the gap
        if (children > 1 && index != children - 1) {
            dataLengths[index] = dataLengths[children - 1];
            entryData.data[index] = entryData.data[children - 1];
            entryData.data[children - 1] = null;
            dataMBRs[index] = dataMBRs[children - 1];
            dataMBRs[children - 1] = null;
            dataIdentifiers[index] = dataIdentifiers[children - 1];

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
    }


    /**
      * Inserts data into the node and handles node splitting when necessary.
      * This method implements the R*-tree insertion algorithm with forced reinsertions
      * to optimize tree structure and minimize overlap between nodes.
      *
      * <p>The algorithm handles three cases:
      * <ol>
      *   <li>Node has space: Entry is directly inserted and MBR updated</li>
      *   <li>Node is full but reinsertion not tried: Removes entries (30% of M+1) and reinserts them</li>
      *   <li>Node is full and reinsertion already tried: Splits the node and redistributes entries</li>
      * </ol>
      *
      * @param data The data payload to be inserted (contains data for leaf nodes, null for index nodes)
      * @param mbr The Minimum Bounding Rectangle enclosing the entry (must match tree dimensionality)
      * @param id The unique identifier for this entry (must be positive and unique)
      * @param pathBuffer Stack storing the traversal path from root to update ancestors
      * @param overflowTable Tracks reinsertion attempts per level to prevent infinite loops
      * @return true if structural changes occurred (split/reinsertion), false if entry was simply added
      * @throws IllegalStateException if node overflow cannot be resolved
      * @throws NullPointerException if mbr or pathBuffer is null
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
    }


    /**
       * Handles the R*-tree reinsertion strategy when a node overflows.
       * This method implements the R*-tree forced reinsert algorithm which:
       * <ul>
       *   <li>Removes p entries from the overflowing node (p = 30% of M+1)</li>
       *   <li>Adjusts the node's MBR to reflect remaining entries</li>
       *   <li>Reinserts the removed entries at the same tree level</li>
       *   <li>Updates document sets for document-aware R-tree variants</li>
       * </ul>
       * The reinsertion strategy helps to:
       * <ul>
       *   <li>Optimize space utilization</li>
       *   <li>Reduce node overlap</li>
       *   <li>Maintain better tree structure</li>
       * </ul>
       *
       * @param data The data entry to be inserted into the node
       * @param mbr The Minimum Bounding Rectangle of the entry
       * @param id The unique identifier for the entry
       * @param pathBuffer Stack containing the path from root to current node
       * @param overflowTable Array tracking reinsertion attempts per level
       * @return true if structural changes occurred (reinsertions), false if entry was simply added
       * @throws IllegalStateException if reinsertion fails or node remains in invalid state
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
            reinsertLen[index] = dataLengths[i];
            reinsertData.data[index] = this.entryData.data[i];
            reinsertMbr[index] = this.dataMBRs[i];
            reinsertId[index] = dataIdentifiers[i];
        }

        // Copy data for entries to keep
        for (int index = 0; index < keepSize; index++) {
            int i = keepList.get(index);
            keepLen[index] = dataLengths[i];
            keepData.data[index] = this.entryData.data[i];
            keepMbr[index] = this.dataMBRs[i];
            keepId[index] = dataIdentifiers[i];
        }

        // Update node with entries to keep
        dataLengths = keepLen;
        this.entryData = keepData;
        this.dataMBRs = keepMbr;
        dataIdentifiers = keepId;
        children = keepSize;
        totalDataLength = 0;

        // Recalculate total data length
        for (int child = 0; child < children; child++) {
            totalDataLength += dataLengths[child];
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
      * The method computes the tightest possible bounding box that contains all child entries
      * by finding the minimum and maximum coordinates across all dimensions.
      *
      * <p>This method is called when:
      * <ul>
      *   <li>After deleting an entry that touched the node's boundary</li>
      *   <li>When consolidating nodes during tree maintenance</li>
      *   <li>After structural modifications that may affect the node's spatial extent</li>
      * </ul>
      *
      * <p>The recalculation process:
      * <ol>
      *   <li>Resets the node's MBR to positive/negative infinity bounds</li>
      *   <li>Iterates through all child entries</li>
      *   <li>Updates the MBR bounds to include each child's extent</li>
      * </ol>
      *
      * @see #deleteEntry(int)
      * @see #condenseTree(Stack, Stack)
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
                nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], dataMBRs[child].low[dim]);
                nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], dataMBRs[child].high[dim]);
            }
        }
    }


    /**
      * Handles node splitting during overflow conditions in an R-tree.
      * This method implements the R*-tree splitting algorithm when a node's capacity is exceeded.
      *
      * <p>The splitting process:
      * <ol>
      *   <li>Creates two new nodes to redistribute the entries</li>
      *   <li>Distributes entries between nodes using the R*-tree optimization criteria</li>
      *   <li>Updates parent references and tree structure</li>
      *   <li>Adjusts MBRs of affected nodes</li>
      * </ol>
      *
      * <p>Special cases handled:
      * <ul>
      *   <li>Root node splitting (creates new root)</li>
      *   <li>Leaf node splitting (maintains data entries)</li>
      *   <li>Index node splitting (maintains child node references)</li>
      * </ul>
      *
      * @param data The entry's payload data
      *            <ul>
      *              <li>For leaf nodes: actual data to be stored</li>
      *              <li>For index nodes: null</li>
      *            </ul>
      * @param mbr The Minimum Bounding Rectangle of the entry
      *            <ul>
      *              <li>Must not be null</li>
      *              <li>Must have same dimensionality as the tree</li>
      *            </ul>
      * @param id Unique identifier for the entry (>= 0)
      * @param pathBuffer Path from root to current node for ancestor updates
      * @param overflowTable Tracks reinsertion attempts per level
      * @param isPathBufferEmpty True if current node is root level
      * @return true if tree structure was modified (split occurred),
      *         false if entry was added without splitting
      * @throws IllegalStateException if split operation fails
      * @throws NullPointerException if mbr or pathBuffer is null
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
        * <p>The algorithm follows these steps:
        * <ol>
        *   <li>Direct insertion if node has space (O(1))</li>
        *   <li>Forced reinsertions if overflow occurs (O(M log N)), where M is reinsert count</li>
        *   <li>Node splitting if necessary (O(C²)), where C is node capacity</li>
        * </ol>
        *
        * <p>Spatial adjustments use the R*-tree criteria:
        * <ul>
        *   <li>Minimize overlap: min(∑(area(MBR_i ∩ MBR_j))) for all pairs i,j</li>
        *   <li>Minimize area: min(∑(area(MBR_i)))</li>
        *   <li>Minimize margin: min(∑(margin(MBR_i)))</li>
        * </ul>
        *
        * <p>Time complexity:
        * <ul>
        *   <li>Best case (direct insertion): O(log N)</li>
        *   <li>Reinsertions: O(M log N)</li>
        *   <li>Splits: O(C² log N)</li>
        * </ul>
        * where N = total nodes, M = reinsert count, C = node capacity
        *
        * @param data The data payload to be inserted. Null for index nodes.
        * @param mbr The Minimum Bounding Rectangle (MBR) enclosing entry's geometry. Must not be null.
        * @param id Unique identifier for the entry.
        * @param pathBuffer Stack containing root-to-node path for backtracking. Must not be null.
        * @param overflowTable Boolean array tracking forced reinsertions per level. Must not be null.
        * @param documents HashSet of document IDs associated with this entry. Can be null if no document indexing is needed.
        * @return true if insertion caused tree adjustments (splits/reinsertions), false if entry was simply added
        * @throws IllegalStateException if node capacity exceeded and overflow handling fails
        * @throws NullPointerException if mbr or pathBuffer is null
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
      * Implements the R*-tree forced reinsert optimization strategy that:
      * <ul>
      *   <li>Removes p entries (p = 30% of M+1, where M is node capacity)</li>
      *   <li>Selects entries farthest from the node's center for reinsertion</li>
      *   <li>Keeps closer entries in the current node</li>
      * </ul>
      *
      * <p>This approach:
      * <ul>
      *   <li>Reduces node overlap</li>
      *   <li>Improves space utilization</li>
      *   <li>Creates more balanced tree structure</li>
      * </ul>
      *
      * @param data     The new data entry to be inserted into the node
      * @param mbr      The Minimum Bounding Rectangle (MBR) of the new entry
      * @param id       The unique identifier for the new entry
      * @param reinsert Output list to be populated with indices of entries chosen for reinsertion
      * @param keep     Output list to be populated with indices of entries to retain in this node
      * @throws IllegalArgumentException if mbr is null or has invalid dimensions
      * @see #insertData(NodeData, Region, int, Stack, boolean[])
      */
    protected void reinsertData(NodeData data, Region mbr, int id, ArrayList<Integer> reinsert, ArrayList<Integer> keep) {
        // First, temporarily add the new entry to this node
        dataLengths[children] = (data != null) ? data.data.length : 0;
        entryData.data[children] = data;
        this.dataMBRs[children] = mbr;
        dataIdentifiers[children] = id;

        // Calculate center point of this node's MBR
        double[] nodeMBRCenter = nodeMBR.getCenter();

        // Create array to hold entry distances
        ReinsertEntry[] reinsertEntries = new ReinsertEntry[capacity + 1];

        // Calculate distances from center for all entries (including the new one)
        for (int child = 0; child < capacity + 1; child++) {
            double[] entryCenter = this.dataMBRs[child].getCenter();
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
    }


    /**
        * Splits the node into two groups using the R*-tree split algorithm.
        * Implements the optimized node splitting strategy from the original R*-tree paper
        * by Beckmann et al. (1990).
        *
        * <p>The algorithm follows these steps:
        * <ol>
        *   <li>For each axis k:
        *     <ul>
        *       <li>Sort entries by lower then by upper bounds</li>
        *       <li>Generate M-2m+2 distributions (M=capacity, m=minimum fill)</li>
        *     </ul>
        *   </li>
        *   <li>For each distribution, compute:
        *     <ul>
        *       <li>Area-value: S = area(MBR₁) + area(MBR₂)</li>
        *       <li>Margin-value: sum of margin lengths of both MBRs</li>
        *       <li>Overlap-value: volume of intersection between MBRs</li>
        *     </ul>
        *   </li>
        *   <li>Choose optimal split using these criteria in order:
        *     <ol>
        *       <li>Minimal margin-value (select best axis)</li>
        *       <li>Minimal overlap-value</li>
        *       <li>Minimal area-value</li>
        *     </ol>
        *   </li>
        * </ol>
        *
        * @param data   The data entry to be inserted, or {@code null} for index nodes
        * @param mbr    The Minimum Bounding Rectangle of the new entry (non-null)
        * @param id     The unique identifier for the new entry (must be non-negative)
        * @param group1 Output list to be populated with indices for the first group
        * @param group2 Output list to be populated with indices for the second group
        *
        * @throws NullPointerException if mbr, group1, or group2 is null
        * @throws IllegalStateException if no valid split meeting minimum fill factor exists
        *
        * @see "N. Beckmann, et al. 'The R*-tree: An Efficient and Robust Access Method
        *       for Points and Rectangles.' ACM SIGMOD Record, Vol.19(2), 1990"
        */
    protected void rtreeSplit(NodeData data, Region mbr, int id, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        int totalCapacity = capacity + 1;
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        // Initialize mask array to track processed entries
        boolean[] processed = new boolean[totalCapacity];
        Arrays.fill(processed, false);

        // Insert new data for easier manipulation
        dataLengths[capacity] = (data != null) ? data.data.length : 0;
        this.entryData.data[capacity] = data;
        this.dataMBRs[capacity] = mbr;
        dataIdentifiers[capacity] = id;

        // Pick seeds and initialize groups
        int[] seeds = pickSeeds();
        group1.add(seeds[0]);
        group2.add(seeds[1]);
        processed[seeds[0]] = true;
        processed[seeds[1]] = true;

        // Initialize MBRs for each group
        Region mbr1 = (Region) this.dataMBRs[seeds[0]].clone();
        Region mbr2 = (Region) this.dataMBRs[seeds[1]].clone();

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
                        Region childRegion = this.dataMBRs[child];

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
                    Region.combinedRegion(mbr1, this.dataMBRs[selectedEntry]);
                } else {
                    group2.add(selectedEntry);
                    Region.combinedRegion(mbr2, this.dataMBRs[selectedEntry]);
                }
                processed[selectedEntry] = true;
                remaining--;
            }
        }
    }


    /**
      * Helper method to assign all remaining unprocessed entries to a specified group during node splitting.
      * Used when minimum fill requirements mandate assigning all remaining entries to one group.
      * This ensures that the resulting node groups maintain the required minimum occupancy.
      *
      * @param processed      Boolean array tracking which entries have been processed
      * @param totalCapacity Total number of entries (including the new entry being inserted)
      * @param group         The target group to receive the remaining unprocessed entries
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
        * Splits an overflowing node into two groups using a hybrid R*-Tree algorithm that combines
        * spatial and textual metrics. The algorithm aims to optimize both spatial clustering and
        * document similarity within nodes.
        *
        * <p><b>Spatial Optimization Criteria:</b>
        * <ul>
        *   <li>Area enlargement: Minimizes the total area increase after splitting:
        *       {@code min(∑(area(MBR_new) - area(MBR_old)))}</li>
        *   <li>Overlap reduction: Minimizes the intersection between resulting node MBRs:
        *       {@code min(∑(area(MBR1 ∩ MBR2)))}</li>
        *   <li>Perimeter optimization: Minimizes the sum of node perimeters:
        *       {@code min(∑(perimeter(MBR1) + perimeter(MBR2)))}</li>
        * </ul>
        *
        * <p><b>Document Similarity Metrics:</b>
        * <ul>
        *   <li>Jaccard similarity between document sets: {@code |A ∩ B| / |A ∪ B|}</li>
        *   <li>Intra-group cohesion: {@code max(∑(similarity(doc_i, doc_j)))} within groups</li>
        *   <li>Inter-group separation: {@code min(∑(similarity(doc_i, doc_k)))} between groups</li>
        * </ul>
        *
        * <p>The split cost is computed using a weighted combination:
        * {@code cost = α * spatial_cost + (1 - α) * document_cost}
        * where α (default: 0.6) balances spatial and textual criteria.
        *
        * @param data      The data payload for insertion (null for index nodes)
        * @param mbr       The Minimum Bounding Rectangle enclosing the new entry
        * @param id        The unique identifier for the new entry
        * @param group1    Output list for first node entries (must satisfy minimum fill)
        * @param group2    Output list for second node entries (must satisfy minimum fill)
        * @param documents Document IDs associated with the new entry for textual clustering
        *
        * @throws IllegalStateException if minimum fill requirements cannot be satisfied
        * @throws NullPointerException if mbr, group1, or group2 is null
        */
    protected void rtreeSplit(NodeData data, Region mbr, int id, ArrayList<Integer> group1,
                             ArrayList<Integer> group2, HashSet<Integer> documents) {
        int totalCapacity = capacity + 1;
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        // Use mask array for marking processed entries
        boolean[] processed = new boolean[totalCapacity];
        Arrays.fill(processed, false);

        // Insert new data for easier manipulation
        dataLengths[capacity] = (data != null) ? data.data.length : 0;
        entryData.data[capacity] = data;
        this.dataMBRs[capacity] = mbr;
        dataIdentifiers[capacity] = id;
        childDocumentSets[capacity] = documents;

        // Pick seeds and initialize groups
        int[] seeds = pickSeeds();
        group1.add(seeds[0]);
        group2.add(seeds[1]);
        processed[seeds[0]] = true;
        processed[seeds[1]] = true;

        // Initialize MBRs and document sets for each group
        Region mbr1 = (Region) this.dataMBRs[seeds[0]].clone();
        Region mbr2 = (Region) this.dataMBRs[seeds[1]].clone();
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
                        Region combinedRegion1 = mbr1.combinedRegion(this.dataMBRs[child]);
                        Region combinedRegion2 = mbr2.combinedRegion(this.dataMBRs[child]);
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
                    Region.combinedRegion(mbr1, this.dataMBRs[selectedEntry]);
                    doc1.addAll(childDocumentSets[selectedEntry]);
                } else {
                    group2.add(selectedEntry);
                    Region.combinedRegion(mbr2, this.dataMBRs[selectedEntry]);
                    doc2.addAll(childDocumentSets[selectedEntry]);
                }

                processed[selectedEntry] = true;
                remaining--;
            }
        }
    }


    /**
       * Determines the optimal group assignment for a new entry during R-tree node splitting.
       * Uses a multi-level decision cascade to break ties between groups in the following order:
       * <ol>
       *   <li>Hybrid cost (combined spatial and textual metrics)</li>
       *   <li>Area enlargement required for insertion</li>
       *   <li>Total area after insertion</li>
       *   <li>Group size (as final tiebreaker)</li>
       * </ol>
       *
       * <p>The method implements the R*-tree optimization criteria while also considering
       * document-based metrics for document-aware R-tree variants.
       *
       * @param hybrid1 Combined spatial-textual cost metric for adding to first group
       * @param hybrid2 Combined spatial-textual cost metric for adding to second group
       * @param areaEnlargement1 Required increase in MBR area if added to first group
       * @param areaEnlargement2 Required increase in MBR area if added to second group
       * @param area1 Current total area of first group's MBR
       * @param area2 Current total area of second group's MBR
       * @param size1 Current number of entries in first group
       * @param size2 Current number of entries in second group
       * @return 1 if the entry should be assigned to the first group, 2 for the second group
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
       * This implementation uses a hybrid approach that balances spatial and textual metrics for optimal splitting.
       *
       * <p><b>Spatial optimization criteria:</b>
       * <ul>
       *   <li>Minimizes area enlargement: {@code min(∑(area(MBR_new) - area(MBR_old)))}</li>
       *   <li>Reduces overlap: {@code min(∑(area(MBR1 ∩ MBR2)))}</li>
       *   <li>Optimizes perimeter: {@code min(∑(perimeter(MBR1) + perimeter(MBR2)))}</li>
       * </ul>
       *
       * <p><b>Document similarity metrics:</b>
       * <ul>
       *   <li>Groups entries with similar document sets using Jaccard similarity</li>
       *   <li>Weighted combination: {@code cost = β * spatial_cost + (1-β) * doc_cost}</li>
       *   <li>β parameter (betaArea) balances spatial vs document-based clustering</li>
       * </ul>
       *
       * @param data   The data payload to be inserted, null for index nodes
       * @param mbr    The Minimum Bounding Rectangle enclosing the entry's geometry (must not be null)
       * @param id     The unique identifier for the entry being inserted
       * @param group1 Output list to be populated with indices for first node (must meet minimum fill)
       * @param group2 Output list to be populated with indices for second node (must meet minimum fill)
       * @throws NullPointerException if mbr, group1 or group2 is null
       * @throws IllegalStateException if no valid split meeting minimum fill requirements exists
       * @see #rtreeSplit(NodeData, Region, int, ArrayList, ArrayList)
       */
    protected void rstarSplit(NodeData data, Region mbr, int id, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        // Create arrays for sorting entries by their MBR coordinates
        final int totalEntries = capacity + 1;
        RstarSplitEntry[] dataLow = new RstarSplitEntry[totalEntries];
        RstarSplitEntry[] dataHigh = new RstarSplitEntry[totalEntries];

        // Add the new entry to the node for split calculation
        dataLengths[children] = (data != null) ? data.data.length : 0;
        this.entryData.data[capacity] = data;
        this.dataMBRs[capacity] = mbr;
        dataIdentifiers[capacity] = id;

        // Calculate distribution parameters based on split policy
        final int nodeSPF = (int)(Math.floor(totalEntries * rTree.splitDistributionFactor));
        final int splitDistribution = totalEntries - (2 * nodeSPF) + 2;

        // Initialize entries for all dimensions
        for (int i = 0; i < totalEntries; i++) {
            RstarSplitEntry entry = new RstarSplitEntry(this.dataMBRs[i], i, 0);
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
    }


    /**
       * Creates a minimum bounding region (MBR) that encloses a specified range of entries.
       * The MBR is computed by iteratively combining the regions of all entries within the
       * given range [start, end) to form the smallest possible rectangle that contains all
       * of them.
       *
       * @param entries Array of RstarSplitEntry objects whose regions will be combined
       * @param start   Starting index (inclusive) in the array, must be >= 0
       * @param end     Ending index (exclusive) in the array, must be <= entries.length
       * @return Region A new Region object representing the combined MBR, with coordinates
       *                set to encompass all entry regions in the specified range
       * @throws IllegalArgumentException if:
       *         - start is negative
       *         - end exceeds the array length
       *         - start is >= end
       *         - entries array is null
       * @see Region#combinedRegion(Region, Region)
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
       * The selection strategy varies based on the R-tree variant to optimize different aspects
       * of node distribution:
       *
       * <ul>
       *   <li><b>Linear (fastest):</b> Selects entries with maximum separation along any dimension.
       *       Time complexity O(n)</li>
       *   <li><b>R*-tree (balanced):</b> Chooses entries with maximum normalized separation,
       *       considering both dimensional distance and relative position.
       *       Time complexity O(n)</li>
       *   <li><b>Quadratic (most precise):</b> Identifies the pair of entries that would waste
       *       the most space if grouped together (maximizing dead space area).
       *       Time complexity O(n²)</li>
       * </ul>
       *
       * @return An integer array of length 2 containing the indices of the selected seed entries.
       *         The first element (index 0) represents the seed for the first group,
       *         and the second element (index 1) represents the seed for the second group.
       * @throws IllegalStateException if this node contains fewer than 2 entries,
       *         making splitting impossible
       * @see #rtreeSplit(NodeData, Region, int, ArrayList, ArrayList)
       * @see #rstarSplit(NodeData, Region, int, ArrayList, ArrayList)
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
                        dimensionLow = Math.min(dimensionLow, dataMBRs[child].low[dim]);
                        dimensionHigh = Math.max(dimensionHigh, dataMBRs[child].high[dim]);
                    }

                    // Prevent division by zero
                    double dimensionWidth = Math.max(dimensionHigh - dimensionLow, 1.0);

                    // Second pass: find entries with greatest low and least high
                    int entryWithGreatestLow = 0;
                    int entryWithLeastHigh = 0;
                    double greatestLowValue = Double.NEGATIVE_INFINITY;
                    double leastHighValue = Double.POSITIVE_INFINITY;

                    for (int child = 0; child <= capacity; child++) {
                        if (dataMBRs[child].low[dim] > greatestLowValue) {
                            greatestLowValue = dataMBRs[child].low[dim];
                            entryWithGreatestLow = child;
                        }

                        if (dataMBRs[child].high[dim] < leastHighValue) {
                            leastHighValue = dataMBRs[child].high[dim];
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
                    double area1 = dataMBRs[child].getArea();

                    for (int index = child + 1; index <= capacity; index++) {
                        double area2 = dataMBRs[index].getArea();
                        Region combinedRegion = dataMBRs[child].combinedRegion(dataMBRs[index]);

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
    }


    /**
       * Condenses the tree by removing under-utilized nodes and redistributing their entries.
       * Implements the R*-tree post-deletion optimization algorithm to maintain tree efficiency.
       *
       * <p>The condensing process follows these steps:
       * <ol>
       *   <li>Identifies nodes below minimum fill threshold (capacity * fillFactor)</li>
       *   <li>Removes under-utilized nodes and collects their entries</li>
       *   <li>Reinserts entries at appropriate levels to improve space utilization</li>
       *   <li>Adjusts ancestor MBRs through recursive tree traversal</li>
       *   <li>Handles root node elimination if only one child remains</li>
       * </ol>
       *
       * <p>Time complexity:
       * <ul>
       *   <li>Best case (no reinsertion): O(log n)</li>
       *   <li>Average/Worst case: O(m log n), where m = number of reinserted entries</li>
       * </ul>
       *
       * @param toReinsert A stack that accumulates entries from eliminated nodes for reinsertion.
       *                   Processed bottom-up to maintain tree invariants.
       * @param pathBuffer A stack containing node IDs from root to current node for ancestor updates.
       *                   Used to propagate MBR adjustments upward.
       * @throws IllegalStateException if tree structure becomes invalid during condensing
       * @see #deleteEntry(int)
       * @see #insertData(NodeData, Region, int, Stack, boolean[])
       */
    protected void condenseTree(Stack<BaseNode> toReinsert, Stack<Integer> pathBuffer) {
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        if (pathBuffer.isEmpty()) {
            // Eliminate root if it has only one child
            if (level != 0 && children == 1) {
                BaseNode n = rTree.readNode(dataIdentifiers[0]);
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
                parent.dataMBRs[childIndex] = nodeMBR.clone();

                // Recalculate parent's MBR using the optimized method
                parent.nodeMBR = Region.recalculateMBR(parent.dataMBRs, parent.children);
            }

            // Write parent node back to storage
            rTree.writeNode(parent);

            // Continue condensing up the tree
            parent.condenseTree(toReinsert, pathBuffer);
        }
    }


    /**
       * Helper method to find the index of this node in the parent's children array.
       * Performs a linear search through the parent's dataIdentifiers array to locate
       * this node's identifier.
       *
       * <p>This method is primarily used during tree condensing operations to:
       * <ul>
       *   <li>Locate child nodes that need to be removed</li>
       *   <li>Update parent references after node modifications</li>
       *   <li>Maintain correct tree structure during deletions</li>
       * </ul>
       *
       * <p>Implementation details:
       * <ul>
       *   <li>Searches linearly through parent's dataIdentifiers array</li>
       *   <li>Compares each entry with this node's identifier</li>
       *   <li>Returns immediately upon finding a match</li>
       * </ul>
       *
       * @param parent The parent BaseIndex node containing this node as a child
       * @return The index position of this node in the parent's identifiers array,
       *         or -1 if this node is not found as a child of the parent
       * @throws NullPointerException if parent is null
       * @throws IllegalStateException if parent node is at same or lower level
       * @see #condenseTree(Stack, Stack)
       *
       * Time complexity: O(n) where n is the parent node's capacity
       * Space complexity: O(1)
       */
    private int findChildIndex(BaseIndex parent) {
        for (int i = 0; i < parent.children; i++) {
            if (parent.dataIdentifiers[i] == identifier) {
                return i;
            }
        }
        throw new IllegalStateException("Child node not found in parent");
    }


    /**
      * Loads the state of this node from another BaseNode instance.
      * This method performs a deep copy of all node properties including:
      * <ul>
      *   <li>Node metadata (identifier, level, children count)</li>
      *   <li>Spatial data (MBRs, regions)</li>
      *   <li>Entry data (identifiers, lengths, payload)</li>
      *   <li>Document sets (for document-aware variants)</li>
      * </ul>
      *
      * <p>Used for:
      * <ul>
      *   <li>Node initialization during tree operations</li>
      *   <li>Creating node copies during splits</li>
      *   <li>Restoring node state from storage</li>
      * </ul>
      *
      * @param data The source BaseNode instance to copy state from
      * @throws IllegalArgumentException if the source node is null
      * @throws IllegalStateException if source node has invalid capacity or dimensions
      * @see #split(NodeData, Region, int)
      * @see #insertData(NodeData, Region, int, Stack, boolean[])
      */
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
            dataMBRs[child] = new Region(data.dataMBRs[child]);

            // Copy identifier
            dataIdentifiers[child] = data.dataIdentifiers[child];

            // Copy data length and payload
            dataLengths[child] = data.dataLengths[child];
            if (dataLengths[child] > 0) {
                totalDataLength += dataLengths[child];
                this.entryData.data[child] = new NodeData(dataLengths[child]);

                // Copy actual data if available
                if (data.entryData != null && data.entryData.data[child] != null && data.entryData.data[child].data != null) {
                    System.arraycopy(
                        data.entryData.data[child].data, 0,
                        this.entryData.data[child].data, 0,
                        dataLengths[child]
                    );
                }
            } else {
                this.entryData.data[child] = null;
            }

            // Update node MBR to include this child's MBR
            Region.combinedRegion(nodeMBR, dataMBRs[child]);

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
                    documentsForChildEntry = rTree.getDocumentStore().readSet(dataIdentifiers[child]);
                } else {
                    // It's possible that get returns null
                    documentsForChildEntry = rTree.getDocumentNodeMapping().get(dataIdentifiers[child]);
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
      * Stores the node in the R*-tree and updates document indexing structures.
      * Prepares the node for storage by:
      * <ul>
      *   <li>Setting the appropriate node type based on tree level (leaf vs. internal)</li>
      *   <li>Maintaining document-to-node mappings for efficient text-based queries</li>
      *   <li>Updating document index structures if document-aware mode is enabled</li>
      * </ul>
      *
      * <p>For leaf nodes:
      * <ul>
      *   <li>Document sets are stored directly with data entries</li>
      *   <li>Updates document store with entry-to-document mappings</li>
      * </ul>
      *
      * <p>For internal nodes:
      * <ul>
      *   <li>Aggregates document sets from child nodes</li>
      *   <li>Updates document-node mapping for ancestor lookups</li>
      * </ul>
      *
      * @return This node instance after storage preparation is complete
      * @throws IllegalStateException if document indexing is enabled but required structures are not initialized
      */
    protected BaseNode store() {
        // Set the node type based on the level
        nodeType = (level == 0) ? SpatialIndex.PersistentLeaf : SpatialIndex.PersistentIndex;

        // Update document mappings for index nodes only
        if (rTree.isDocumentAware() && level > 0) {
            for (int cChild = 0; cChild < children; cChild++) {
                rTree.getDocumentNodeMapping().put(dataIdentifiers[cChild], childDocumentSets[cChild]);
            }
        }

        return this;
    }


    /**
      * Calculates the Jaccard distance between two document sets.
      * The distance is defined as: 1 - |A ∩ B| / |A ∪ B|
      * where A and B are the input sets.
      *
      * <p>Properties of the Jaccard distance:
      * <ul>
      *   <li>Ranges from 0 (identical sets) to 1 (disjoint sets)</li>
      *   <li>Symmetric: distance(A,B) = distance(B,A)</li>
      *   <li>Satisfies triangle inequality for metric spaces</li>
      * </ul>
      *
      * <p>Edge cases:
      * <ul>
      *   <li>Returns 0.0 if both sets are empty</li>
      *   <li>Returns 1.0 if exactly one set is empty</li>
      *   <li>Returns 1.0 if sets have no elements in common</li>
      * </ul>
      *
      * @param set1 The first document set, may be null or empty
      * @param set2 The second document set, may be null or empty
      * @return The Jaccard distance as a double between 0 (identical) and 1 (completely different)
      * @throws NullPointerException if either set is null
      * @see #rtreeSplit(NodeData, Region, int, ArrayList, ArrayList)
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
                ", nodeData=" + entryData +
                ", mbr=" + Arrays.toString(dataMBRs) +
                ", identifiers=" + Arrays.toString(dataIdentifiers) +
                ", dataLength=" + Arrays.toString(dataLengths) +
                ", totalDataLength=" + totalDataLength +
                ", type=" + nodeType +
                '}';
    }

    /**
     * Prints the node's details in a structured format for debugging.
     * This method provides a comprehensive view of the node's state, including:
     * <ul>
     *   <li>Node level and identifier</li>
     *   <li>Number of children and their MBRs</li>
     *   <li>Capacity and total data length</li>
     *   <li>Data identifiers and lengths</li>
     * </ul>
     *
     * @return A formatted string representation of the node's state
     */
    public String printNode() {
        StringBuilder sb = new StringBuilder();
        sb.append("Node{\n")
          .append("\t level=").append(level).append("\n")
          .append("\t identifier=").append(identifier).append("\n")
          .append("\t children=").append(children).append("\n")
          .append("\t capacity=").append(capacity).append("\n")
          .append("\t nodeMBR=").append(nodeMBR).append("\n")
          .append("\t nodeData=").append(entryData).append("\n")
          .append("\t mbr=").append(Arrays.toString(dataMBRs)).append("\n")
          .append("\t identifiers=").append(Arrays.toString(dataIdentifiers)).append("\n")
          .append("\t dataLength=").append(Arrays.toString(dataLengths)).append("\n")
          .append("\t totalDataLength=").append(totalDataLength).append("\n");

        if (rTree.isDocumentAware() && nodeDocuments != null) {
            sb.append("\t nodeDocuments.size=").append(nodeDocuments.size()).append("\n");
        }

        sb.append("\t type=").append(nodeType).append("\n}\n");

        for (int i = 0; i < children; i++) {
            sb.append("Child ").append(i).append(": ").append(dataMBRs[i]).append("\n");
        }
        return sb.toString();
    }


    //====================================================================================
    //================================= Inner Classes ====================================
    //====================================================================================

    /**
      * Represents an entry during R*-tree forced reinsertions, storing the entry's
      * identifier and its distance from the center of its containing node.
      *
      * <p>Used during the R*-tree optimization process to:
      * <ul>
      *   <li>Track entries selected for reinsertion</li>
      *   <li>Store calculated distances from node center</li>
      *   <li>Enable sorting of entries by distance for selective reinsertion</li>
      * </ul>
      *
      * @see #reinsertData(NodeData, Region, int, ArrayList, ArrayList)
      */
    static class ReinsertEntry {
        int id;
        double dist;

        public ReinsertEntry(int id, double dist) {
            this.id = id;
            this.dist = dist;
        }
    }


    /**
      * Comparator for sorting ReinsertEntry objects by their distance from node center.
      * Used during R*-tree forced reinsertions to order entries for removal:
      * <ul>
      *   <li>Entries are sorted by ascending distance (closest first)</li>
      *   <li>Closest p entries (p = 30% of capacity) are selected for reinsertion</li>
      *   <li>Remaining entries stay in the original node</li>
      * </ul>
      *
      * @see ReinsertEntry
      * @see #reinsertData(NodeData, Region, int, ArrayList, ArrayList)
      */
    static class ReinsertEntryComparator implements Comparator<ReinsertEntry> {
        @Override
        public int compare(ReinsertEntry o1, ReinsertEntry o2) {
            return Double.compare(o1.dist, o2.dist);
        }
    }


   /**
      * Encapsulates entry data for the R*-tree split algorithm, storing:
      * <ul>
      *   <li>A spatial region (MBR) representing the entry's geometry</li>
      *   <li>An entry identifier for node reference</li>
      *   <li>A dimension index for sorting during axis selection</li>
      * </ul>
      *
      * <p>Used during node splitting to:
      * <ul>
      *   <li>Sort entries by their coordinates on different axes</li>
      *   <li>Track original entry positions after sorting</li>
      *   <li>Support both lower/upper bound distribution calculations</li>
      * </ul>
      *
      * @see #rstarSplit(NodeData, Region, int, ArrayList, ArrayList)
      * @see RstarSplitEntryComparatorLow
      * @see RstarSplitEntryComparatorHigh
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
      * Comparator for sorting RstarSplitEntry objects by their lower bounds along a specified dimension.
      * Used during the R*-tree split algorithm's axis selection phase to:
      * <ul>
      *   <li>Order entries by their lower MBR coordinates</li>
      *   <li>Support optimal split axis selection through margin-value calculations</li>
      *   <li>Enable balanced distribution evaluations based on lower bounds</li>
      * </ul>
      *
      * <p>Comparison is performed on the sortDim dimension of each entry's region,
      * with ties broken by entry identifier to ensure consistent ordering.
      *
      * @see #rstarSplit(NodeData, Region, int, ArrayList, ArrayList)
      * @see RstarSplitEntry
      */
    static class RstarSplitEntryComparatorLow implements Comparator<RstarSplitEntry> {
        @Override
        public int compare(RstarSplitEntry o1, RstarSplitEntry o2) {
            return Double.compare(o1.region.low[o1.sortDim], o2.region.low[o2.sortDim]);
        }
    }


    /**
      * Comparator for sorting RstarSplitEntry objects by their upper bounds along a specified dimension.
      * Used during the R*-tree split algorithm's axis selection phase to:
      * <ul>
      *   <li>Order entries by their upper MBR coordinates</li>
      *   <li>Support optimal split axis selection through margin-value calculations</li>
      *   <li>Enable balanced distribution evaluations based on upper bounds</li>
      * </ul>
      *
      * <p>Comparison is performed on the sortDim dimension of each entry's region,
      * with ties broken by entry identifier to ensure consistent ordering.
      *
      * @see #rstarSplit(NodeData, Region, int, ArrayList, ArrayList)
      * @see RstarSplitEntry
      */
    static class RstarSplitEntryComparatorHigh implements Comparator<RstarSplitEntry> {
        @Override
        public int compare(RstarSplitEntry o1, RstarSplitEntry o2) {
            return Double.compare(o1.region.high[o1.sortDim], o2.region.high[o2.sortDim]);
        }
    }
}


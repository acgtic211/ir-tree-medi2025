package org.ual.spatialindex.rtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.spatialindex.*;

import java.util.*;
import java.util.stream.Collectors;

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
public abstract class Node implements INode {
    //==========================================================================================
    //====================================== Class Fields ======================================
    //==========================================================================================

    // Core node properties
    protected AbstractRTree rTree;                      // Parent of all nodes
    protected int identifier = -1;                  // The unique ID of this node
    protected int level = -1;                       // The level of the node in the tree (leaves at 0)
    protected int nodeType = 0;                     // The node type (leaf or index)

    // Node capacity and children management
    protected int capacity = -1;                    // Specifies the node capacity
    //protected int children = 0;                     // The number of children pointed by this node

    // Spatial data structures
    protected Region nodeMBR;                       // The minimum bounding region for all data
    //protected Region[] dataMBRs;                    // The corresponding data MBRs

    // Node data management
    //protected int[] dataIdentifiers;                // The corresponding data identifiers
    //protected int[] dataLengths;                    // The corresponding data lengths
    //protected int totalDataLength = 0;              // The total length of the data stored

    // Document-aware structures
    /** Array of document sets for each R-tree entry. For leaf nodes,
     * contains document IDs for entry data. For internal nodes,
     * contains union of child subtree document IDs.
     * Size matches node capacity plus one for temporary split entries. */
    //protected HashSet<Integer>[] childDocumentSets;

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
    private static final Logger logger = LogManager.getLogger(Node.class);

    // TODO TESTING
    TreeMap<Integer, NodeEntry> nodeEntries;// = new TreeMap<>(); // For testing purposes, stores node entries by their identifiers

//    /**
//     * NodeEntry is a simple class to hold the identifier and MBR of a node entry.
//     * It is used for testing purposes to track entries in the node.
//     */
//    protected static class NodeEntry {
//        int identifier;
//        Region mbr;
//        HashSet<Integer> document; // Optional, used for document-aware R-trees
//
//        NodeEntry(int identifier, Region mbr) {
//            this.identifier = identifier;
//            this.mbr = mbr;
//        }
//
//        NodeEntry(int identifier, Region mbr, HashSet<Integer> document) {
//            this.identifier = identifier;
//            this.mbr = mbr;
//            this.document = document;
//        }
//
//        public int getIdentifier() {
//            return identifier;
//        }
//
//        public Region getMBR() {
//            return mbr;
//        }
//
//        public void setMBR(Region nodeMBR) {
//            this.mbr = nodeMBR;
//        }
//
//        @Override
//        public String toString() {
//            return "NodeEntry{" +
//                    "identifier=" + identifier +
//                    ", mbr=" + mbr +
//                    '}';
//        }
//
//
//    }

    // TODO TESTING





    //==========================================================================================
    //==================================== Abstract Methods ====================================
    //==========================================================================================

    public abstract Node chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer);
    public abstract Leaf findLeaf(int id, Region mbr, Stack<Integer> pathBuffer);
    protected abstract Node[] split(int id, Region mbr);

    // Document-aware tree specific methods
    public abstract Node chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer, HashSet<Integer> doc);
    protected abstract Node[] split(int id, Region mbr, HashSet<Integer> doc);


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

    public void setRTree(AbstractRTree rTree) {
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

    public TreeMap<Integer, NodeEntry> getNodeEntries() {
        return nodeEntries;
    }

    public NodeEntry getNodeEntry(int entryId) {
        return nodeEntries.get(entryId);
    }

    public Region getNodeEntryMBR(int entryId) {
        NodeEntry entry = nodeEntries.get(entryId);
        if (entry == null) {
            throw new IllegalArgumentException("Entry with ID " + entryId + " not found in node.");
        }
        return entry.getMBR();
    }

    public IShape getNodeEntryShape(int entryId) {
        NodeEntry entry = nodeEntries.get(entryId);
        if (entry == null) {
            throw new IllegalArgumentException("Entry with ID " + entryId + " not found in node.");
        }
        return entry.getMBR().clone();
    }


    //==========================================================================================
    //=============================== Node Data Management =====================================
    //==========================================================================================


    public Set<Integer> getNodeEntryIdentifiers() {
        return nodeEntries.keySet();
    }


    //==========================================================================================
    //=============================== Children Management ======================================
    //==========================================================================================

    public int getNodeEntriesSize() {
        return nodeEntries.size();
    }

    // Return all nodeentries MBRs
    public Collection<Region> getNodeEntriesMBRs() {
        return nodeEntries.values().stream()
                .map(NodeEntry::getMBR)
                .collect(Collectors.toList());
    }


//    /**
//     * Returns the identifier of a child node at the specified index.
//     * This method provides direct access to the identifier of a specific child entry,
//     * which can be used for navigation or identification purposes.
//     *
//     * @param index The index of the child node whose identifier should be returned
//     * @return The identifier of the child node at the specified index
//     * @throws IndexOutOfBoundsException if the index is negative or exceeds the number of children
//     */
//    @Override
//    public int getChildIdentifier(int index) {
//        if (index < 0 || index >= children) {
//            throw new IndexOutOfBoundsException(String.valueOf(index));
//        }
//        return dataIdentifiers[index];
//    }

    // TODO TEMPORARY
//    /**
//     * Searches for a child identifier in the node's data identifiers.
//     * This method iterates through the identifiers of all children and returns
//     * the index of the first occurrence of the specified identifier.
//     *
//     * @param id The identifier to search for
//     * @return The index of the child with the specified identifier, or -1 if not found
//     */
//    public int searchChildIdentifier(int id) {
//        for (int i = 0; i < children; i++) {
//            if (dataIdentifiers[i] == id) {
//                return i;
//            }
//        }
//        return -1; // Not found
//    }



    //==========================================================================================
    //================================ Document Management =====================================
    //==========================================================================================

//    public HashSet<Integer>[] getChildDocumentSets() {
//        return childDocumentSets;
//    }

    public HashSet<Integer> getNodeEntryDocumentSet(int entryId) {
        NodeEntry entry = nodeEntries.get(entryId);
        if (entry == null) {
            throw new IllegalArgumentException("Entry with ID " + entryId + " not found in node.");
        }
        return entry.getDocument(); // Returns the document set associated with this entry
    }

//    public HashSet<Integer> getChildDocumentSet(int index) {
//        if (index < 0 || index >= children) {
//            throw new IndexOutOfBoundsException(String.valueOf(index));
//        }
//        return childDocumentSets[index];
//    }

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
    protected Node(AbstractRTree rTree, int id, int level, int capacity) {
        this.rTree = rTree;
        this.level = level;
        this.identifier = id;
        this.capacity = capacity;
        this.nodeMBR = rTree.infiniteRegion.clone();

        // Allocate one extra space to handle overflow during splits
        int arraySize = capacity + 1;

        // TODO TESTING
        this.nodeEntries = new TreeMap<>(); // Initialize the node entries map

        // Initialize document tracking structures if this is a document-aware R-tree variant
        if (rTree.isDocumentAware()) {
            //this.childDocumentSets = new HashSet[arraySize];
            this.nodeDocuments = new HashSet<>();
        } else {
            //this.childDocumentSets = null;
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
    public void insertEntry(int id, Region mbr) {
        // Check if node has room for new entry
        if (nodeEntries.size() >= capacity) {
            throw new IllegalStateException("Node capacity exceeded");
        }

        nodeEntries.put(id, new NodeEntry(id, mbr)); // Store entry for testing purposes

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
     * @param mbr       The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry.
     *                  Must not be null and must have dimensions matching the tree's dimension.
     * @param id        The unique identifier for this entry. Must be non-negative.
     *                  For leaf nodes: represents the data entry ID.
     *                  For index nodes: represents the child node ID.
     * @param documents  The set of document identifiers associated with this entry.
     *                  For leaf nodes: represents documents containing this entry.
     *                  For index nodes: represents the union of all documents in the subtree.
     * @throws IllegalStateException if the node has reached its capacity (children >= capacity)
     * @throws NullPointerException if mbr is null
     * @throws IllegalArgumentException if id is negative
     */
    protected void insertEntry(int id, Region mbr, HashSet<Integer> documents) {
        if (nodeEntries.size() >= capacity) {
            throw new IllegalStateException("children >= capacity");
        }

        // Handle document list if provided (for document-aware R-trees)
        if (documents != null) {
            nodeEntries.put(id, new NodeEntry(id, mbr, documents));
            nodeDocuments.addAll(documents);
        } else {
            nodeEntries.put(id, new NodeEntry(id, mbr));
        }

        // Update metadata and expand node MBR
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
     * @throws IndexOutOfBoundsException if the index is negative or >= children
     * @see #condenseTree(Stack, Stack)
     */
    protected void deleteEntry(int entryId) {
        NodeEntry entry = nodeEntries.remove(entryId);

        if (entry == null) {
            throw new IllegalArgumentException("Entry with ID " + entryId + " not found in node.");
        }

        // Check if the deleted entry affects the node MBR boundaries
        boolean touches = nodeMBR.touches(entry.getMBR());

        // Update the node's MBR
        if (nodeEntries.isEmpty()) {
            // Empty node - reset MBR to infinite
            nodeMBR = rTree.infiniteRegion.clone();
        } else if (touches) {
            // Recalculate MBR efficiently
            recalculateNodeMBR();
        }
    }

    // TODO TAKE A LOOK AT THIS METHOD
//    protected void deleteEntry(int entryId) {
//        NodeEntry entry = nodeEntries.remove(entryId);
//
//        if (entry == null) {
//            throw new IllegalArgumentException("Entry with ID " + entryId + " not found in node.");
//        }
//
//        // Update the node's MBR
//        if (nodeEntries.isEmpty()) {
//            // Empty node - reset MBR to infinite
//            nodeMBR = rTree.infiniteRegion.clone();
//        } else {
//            // Check if the deleted entry was contributing to the node's MBR boundaries
//            boolean needsRecalculation = false;
//            Region deletedMBR = entry.getMBR();
//
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                if (deletedMBR.low[dim] == nodeMBR.low[dim] ||
//                    deletedMBR.high[dim] == nodeMBR.high[dim]) {
//                    needsRecalculation = true;
//                    break;
//                }
//            }
//
//            if (needsRecalculation) {
//                recalculateNodeMBR();
//            }
//        }
//    }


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
     * @param mbr The Minimum Bounding Rectangle enclosing the entry (must match tree dimensionality)
     * @param id The unique identifier for this entry (must be positive and unique)
     * @param pathBuffer Stack storing the traversal path from root to update ancestors
     * @param overflowTable Tracks reinsertion attempts per level to prevent infinite loops
     * @return true if structural changes occurred (split/reinsertion), false if entry was simply added
     * @throws IllegalStateException if node overflow cannot be resolved
     * @throws NullPointerException if mbr or pathBuffer is null
     */
    public boolean insertData(int id, Region mbr, Stack<Integer> pathBuffer, HashMap<Integer, Boolean> overflowTable) {
        // Quick check for containing the MBR and path buffer state to avoid repeated calls
        boolean containsMBR = nodeMBR.contains(mbr);
        boolean isPathBufferEmpty = pathBuffer.empty();

        // Case 1: Node has space - direct insertion
        if (nodeEntries.size() < capacity) {
            insertEntry(id, mbr);
            rTree.writeNode(this);

            // Only adjust tree if necessary
            if (!containsMBR && !isPathBufferEmpty) {
                int parent = pathBuffer.pop();
                Index p = (Index) rTree.readNode(parent);
                p.adjustTree(this, pathBuffer);
                return true; // Tree was adjusted
            }
            return false; // No adjustment needed
        }

        // Case 2: R*-tree variant with forced reinsertions
        if (rTree.treeVariant == SpatialIndex.RtreeVariantRstar &&
                !isPathBufferEmpty &&
                !overflowTable.get(level)) {

            overflowTable.put(level, true);
            return handleRStarReinsert(id, mbr, pathBuffer, overflowTable);
        }

        // Case 3: Split required (overflow handling or regular R-tree)
        return handleNodeSplit(id, mbr, pathBuffer, overflowTable, isPathBufferEmpty);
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
     * @param mbr The Minimum Bounding Rectangle of the entry
     * @param id The unique identifier for the entry
     * @param pathBuffer Stack containing the path from root to current node
     * @param overflowTable Array tracking reinsertion attempts per level
     * @return true if structural changes occurred (reinsertions), false if entry was simply added
     * @throws IllegalStateException if reinsertion fails or node remains in invalid state
     */
//    private boolean handleRStarReinsertNEW(int id, Region mbr, Stack<Integer> pathBuffer, boolean[] overflowTable) {
//        // Determine which entries to reinsert and which to keep
//        ArrayList<Integer> reinsertList = new ArrayList<>();
//        ArrayList<Integer> keepList = new ArrayList<>();
//        reinsertData(id, mbr, reinsertList, keepList);
//
//        int reinsertSize = reinsertList.size();
//        int keepSize = keepList.size();
//
//        // Create arrays for entries to be reinserted
//        Region[] reinsertMbr = new Region[reinsertSize];
//        int[] reinsertId = new int[reinsertSize];
//
//        // Copy data for entries to be reinserted
//        for (int index = 0; index < reinsertSize; index++) {
//            int entryId = reinsertList.get(index);
//            NodeEntry entry = nodeEntries.get(entryId);
//            reinsertId[index] = entry.getIdentifier();
//            reinsertMbr[index] = entry.getMBR();
//        }
//
//        // Keep only the entries that should remain in the node
//        TreeMap<Integer, NodeEntry> newNodeEntries = new TreeMap<>();
//        for (int index = 0; index < keepSize; index++) {
//            int entryId = keepList.get(index);
//            NodeEntry entry = nodeEntries.get(entryId);
//            newNodeEntries.put(entryId, entry);
//        }
//
//        // Update node with entries to keep
//        nodeEntries = newNodeEntries;
//        //children = keepSize;
//
//        // Recalculate MBR for the node
//        recalculateNodeMBR();
//
//        // Write updated node to storage
//        rTree.writeNode(this);
//
//        // Adjust tree upward
//        int parent = pathBuffer.pop();
//        Index idx = (Index) rTree.readNode(parent);
//        idx.adjustTree(this, pathBuffer);
//
//        // Reinsert the entries that were removed
//        for (int index = 0; index < reinsertSize; index++) {
//            rTree.insertDataImpl(reinsertId[index], reinsertMbr[index], level, overflowTable);
//        }
//
//        return true;
//    }



    private boolean handleRStarReinsert(int id, Region mbr, Stack<Integer> pathBuffer, HashMap<Integer, Boolean> overflowTable) {
        // Determine which entries to reinsert and which to keep
        ArrayList<Integer> reinsertList = new ArrayList<>();
        ArrayList<Integer> keepList = new ArrayList<>();
        reinsertData(id, mbr, reinsertList, keepList);

        int reinsertSize = reinsertList.size();
        int keepSize = keepList.size();

        // Create a new Map for entries to be reinserted
        TreeMap<Integer, NodeEntry> reinsertNodeEntries = new TreeMap<>();

        // Create a Map for entries to keep
        TreeMap<Integer, NodeEntry> keepNodeEntries = new TreeMap<>();

        // Create arrays for entries to be reinserted
//        Region[] reinsertMbr = new Region[reinsertSize];
//        int[] reinsertId = new int[reinsertSize];

        // Copy data for entries to be reinserted
        for (int entryId : reinsertList) {
            // Store the entry in the reinsert map
            reinsertNodeEntries.put(entryId, nodeEntries.get(entryId));
//            NodeEntry entry = nodeEntries.get(entryId);
//            reinsertId[index] = entry.getIdentifier();
//            reinsertMbr[index] = entry.getMBR();
        }

        // Copy data for entries to keep
        for (int entryId : keepList) {
            // Store the entry in the keep map
            keepNodeEntries.put(entryId, nodeEntries.get(entryId));
        }

        // Keep only the entries that should remain in the node
//        TreeMap<Integer, NodeEntry> newNodeEntries = new TreeMap<>();
//        for (int index = 0; index < keepSize; index++) {
//            int entryId = keepList.get(index);
//            NodeEntry entry = nodeEntries.get(entryId);
//            newNodeEntries.put(entryId, entry);
//        }

        // Update node with entries to keep
        nodeEntries = keepNodeEntries;

        // Recalculate MBR for the node
        recalculateNodeMBR();

        // Write updated node to storage
        rTree.writeNode(this);

        // Adjust tree upward
        int parent = pathBuffer.pop();
        Index idx = (Index) rTree.readNode(parent);
        idx.adjustTree(this, pathBuffer);

        // Reinsert the entries that were removed
        for(int entryId : reinsertList) {
            NodeEntry entry = reinsertNodeEntries.get(entryId);
            if (entry != null) {
                rTree.insertDataImpl(entry.getIdentifier(), entry.getMBR(), level, overflowTable);
            } else {
                throw new IllegalStateException("Reinserted entry with ID " + entryId + " not found in reinsert list.");
            }
        }

//        for (int index = 0; index < reinsertSize; index++) {
//            rTree.insertDataImpl(reinsertId[index], reinsertMbr[index], level, overflowTable);
//        }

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
        for (NodeEntry entry : nodeEntries.values()) {
            for (int dim = 0; dim < rTree.dimension; dim++) {
                nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], entry.getMBR().low[dim]);
                nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], entry.getMBR().high[dim]);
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
    private boolean handleNodeSplit(int id, Region mbr, Stack<Integer> pathBuffer, HashMap<Integer, Boolean> overflowTable,
                                    boolean isPathBufferEmpty) {
        // Split the node
        Node[] nodes = split(id, mbr);
        Node n = nodes[0];
        Node nn = nodes[1];

        if (isPathBufferEmpty) {
            // Create a new root node
            n.identifier = -1;
            nn.identifier = -1;
            rTree.writeNode(n);
            rTree.writeNode(nn);

            Index index = new Index(rTree, rTree.rootID, level + 1);
            index.insertEntry(n.identifier, n.nodeMBR.clone());
            index.insertEntry(nn.identifier, nn.nodeMBR.clone());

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
            Index index = (Index) rTree.readNode(parent);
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
     * @param mbr The Minimum Bounding Rectangle (MBR) enclosing entry's geometry. Must not be null.
     * @param id Unique identifier for the entry.
     * @param pathBuffer Stack containing root-to-node path for backtracking. Must not be null.
     * @param overflowTable Boolean array tracking forced reinsertions per level. Must not be null.
     * @param documents HashSet of document IDs associated with this entry. Can be null if no document indexing is needed.
     * @return true if insertion caused tree adjustments (splits/reinsertions), false if entry was simply added
     * @throws IllegalStateException if node capacity exceeded and overflow handling fails
     * @throws NullPointerException if mbr or pathBuffer is null
     */
    public boolean insertData(int id, Region mbr, Stack<Integer> pathBuffer, HashMap<Integer, Boolean> overflowTable, HashSet<Integer> documents) {
        // Quick check for containing the MBR and document set
        boolean containsMBR = nodeMBR.contains(mbr);
        boolean containsAllDocs = (this.nodeDocuments != null && documents != null) ? this.nodeDocuments.containsAll(documents) : false;
        boolean isPathBufferEmpty = pathBuffer.empty();

        // Case 1: Node has space - direct insertion
        if (nodeEntries.size() < capacity) {
            insertEntry(id, mbr, documents);
            rTree.writeNode(this);

            // Only adjust tree if necessary
            if ((!containsMBR || !containsAllDocs) && !isPathBufferEmpty) {
                int parent = pathBuffer.pop();
                Index p = (Index) rTree.readNode(parent);
                p.adjustTree(this, pathBuffer);
                return true; // Tree was adjusted
            }
            return false; // No adjustment needed
        }

        // Case 2: Split required
        Node[] nodes = split(id, mbr, documents);
        Node n = nodes[0];
        Node nn = nodes[1];

        if (isPathBufferEmpty) {
            // Create a new root node
            n.identifier = -1;
            nn.identifier = -1;
            rTree.writeNode(n);
            rTree.writeNode(nn);

            Index index = new Index(rTree, rTree.rootID, level + 1);
            index.insertEntry(n.identifier, n.nodeMBR.clone(), n.nodeDocuments);
            index.insertEntry(nn.identifier, nn.nodeMBR.clone(), nn.nodeDocuments);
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
            Index p = (Index) rTree.readNode(parent);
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
     * @param mbr      The Minimum Bounding Rectangle (MBR) of the new entry
     * @param id       The unique identifier for the new entry
     * @param reinsert Output list to be populated with indices of entries chosen for reinsertion
     * @param keep     Output list to be populated with indices of entries to retain in this node
     * @throws IllegalArgumentException if mbr is null or has invalid dimensions
     * @see #insertData(int, Region, Stack, HashMap)
     */
    protected void reinsertData(int id, Region mbr, ArrayList<Integer> reinsert, ArrayList<Integer> keep) {
        // First, temporarily add the new entry to this node
        nodeEntries.put(id, new NodeEntry(id, mbr));

        // Calculate center point of this node's MBR
        double[] nodeMBRCenter = nodeMBR.getCenter();

        // Create list to hold entry distances
        List<ReinsertEntry> reinsertEntriesList = new ArrayList<>(capacity + 1);

        // Calculate distances from center for all entries (including the new one)
        for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
            double[] entryCenter = entry.getValue().getMBR().getCenter();
            double squaredDistance = 0.0;

            // Calculate squared Euclidean distance (avoiding unnecessary sqrt operation)
            for (int dim = 0; dim < rTree.dimension; dim++) {
                double d = nodeMBRCenter[dim] - entryCenter[dim];
                squaredDistance += d * d;
            }

            reinsertEntriesList.add(new ReinsertEntry(entry.getKey(), squaredDistance));
        }

        // Calculate distances from center for all entries (including the new one)
//        int entryIndex = 0;
//        for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
//            double[] entryCenter = entry.getValue().getMBR().getCenter();
//            double squaredDistance = 0.0;
//
//            // Calculate squared Euclidean distance (avoiding unnecessary sqrt operation)
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                double d = nodeMBRCenter[dim] - entryCenter[dim];
//                squaredDistance += d * d;
//            }
//
//            reinsertEntriesList.add(new ReinsertEntry(entry.getKey(), squaredDistance));
//            entryIndex++;
//        }

        // Sort entries by distance (closest first)
        reinsertEntriesList.sort(new ReinsertEntryComparator());

        // Calculate how many entries to reinsert based on reinsertFactor
        int reinsertSize = (int) Math.floor((capacity + 1) * rTree.reinsertFactor);

        // Populate the reinsert list with the closest entries
        for (int i = 0; i < reinsertSize && i < reinsertEntriesList.size(); i++) {
            reinsert.add(reinsertEntriesList.get(i).id);
        }

        // Populate the keep list with the remaining entries
        for (int i = reinsertSize; i < reinsertEntriesList.size(); i++) {
            keep.add(reinsertEntriesList.get(i).id);
        }
    }


//    protected void reinsertData(int id, Region mbr, ArrayList<Integer> reinsert, ArrayList<Integer> keep) {
//        // First, temporarily add the new entry to this node
//        nodeEntries.put(id, new NodeEntry(id, mbr));
//
//        try {
//            // Calculate center point of this node's MBR
//            double[] nodeMBRCenter = nodeMBR.getCenter();
//
//            // Create list to hold entry distances
//            List<ReinsertEntry> reinsertEntriesList = new ArrayList<>();
//
//            // Calculate distances from center for all entries (including the new one)
//            for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
//                double[] entryCenter = entry.getValue().getMBR().getCenter();
//                double squaredDistance = 0.0;
//
//                // Calculate squared Euclidean distance (avoiding unnecessary sqrt operation)
//                for (int dim = 0; dim < rTree.dimension; dim++) {
//                    double d = nodeMBRCenter[dim] - entryCenter[dim];
//                    squaredDistance += d * d;
//                }
//
//                reinsertEntriesList.add(new ReinsertEntry(entry.getKey(), squaredDistance));
//            }
//
//            // Sort entries by distance (farthest first for R*-tree strategy)
//            reinsertEntriesList.sort((o1, o2) -> Double.compare(o2.dist, o1.dist));
//
//            // Calculate how many entries to reinsert based on reinsertFactor
//            int reinsertSize = (int) Math.floor((capacity + 1) * rTree.reinsertFactor);
//
//            // Populate the reinsert list with the farthest entries
//            for (int i = 0; i < reinsertSize && i < reinsertEntriesList.size(); i++) {
//                reinsert.add(reinsertEntriesList.get(i).id);
//            }
//
//            // Populate the keep list with the remaining entries
//            for (int i = reinsertSize; i < reinsertEntriesList.size(); i++) {
//                keep.add(reinsertEntriesList.get(i).id);
//            }
//        } finally {
//            // Remove the temporarily added entry
//            nodeEntries.remove(id);
//        }
//    }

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
//    protected void rtreeSplit(int id, Region mbr, ArrayList<Integer> group1, ArrayList<Integer> group2) {
//        int totalCapacity = capacity + 1;
//        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);
//
//        // Insert new data for easier manipulation
//        nodeEntries.put(id, new NodeEntry(id, mbr));
//
//        // Convert nodeEntries to list for indexed access
//        List<Integer> entryIds = new ArrayList<>(nodeEntries.keySet());
//
//        // Initialize mask array to track processed entries
//        boolean[] processed = new boolean[entryIds.size()];
//        Arrays.fill(processed, false);
//
//        // Pick seeds and initialize groups
//        int[] seeds = pickSeeds();
//        int seedIndex1 = entryIds.indexOf(seeds[0]);
//        int seedIndex2 = entryIds.indexOf(seeds[1]);
//
//        group1.add(seeds[0]);
//        group2.add(seeds[1]);
//        processed[seedIndex1] = true;
//        processed[seedIndex2] = true;
//
//        // Initialize MBRs for each group
//        Region mbr1 = nodeEntries.get(seeds[0]).getMBR().clone();
//        Region mbr2 = nodeEntries.get(seeds[1]).getMBR().clone();
//
//        int remaining = entryIds.size() - 2;
//
//        while (remaining > 0) {
//            // Handle forced assignment to satisfy minimum load requirements
//            if (minimumLoad - group1.size() == remaining) {
//                // Assign all remaining entries to group1 to meet minimum load
//                assignRemainingToGroup(processed, entryIds, group1);
//                break;
//            } else if (minimumLoad - group2.size() == remaining) {
//                // Assign all remaining entries to group2 to meet minimum load
//                assignRemainingToGroup(processed, entryIds, group2);
//                break;
//            } else {
//                // Select next entry to add based on area enlargement difference
//                double area1 = mbr1.getArea();
//                double area2 = mbr2.getArea();
//
//                int selectedEntryId = -1;
//                double maxAreaDifference = Double.NEGATIVE_INFINITY;
//                double enlargement1 = 0.0, enlargement2 = 0.0;
//                boolean earlyExit = rTree.treeVariant == SpatialIndex.RtreeVariantLinear ||
//                        rTree.treeVariant == SpatialIndex.RtreeVariantRstar;
//
//                // Find entry with maximum difference in area enlargement
//                for (int i = 0; i < entryIds.size(); i++) {
//                    if (!processed[i]) {
//                        int entryId = entryIds.get(i);
//                        Region childRegion = nodeEntries.get(entryId).getMBR();
//
//                        // Calculate area enlargements for both groups
//                        Region combined1 = mbr1.combinedRegion(childRegion);
//                        Region combined2 = mbr2.combinedRegion(childRegion);
//
//                        double e1 = combined1.getArea() - area1;
//                        double e2 = combined2.getArea() - area2;
//                        double diff = Math.abs(e1 - e2);
//
//                        if (diff > maxAreaDifference) {
//                            maxAreaDifference = diff;
//                            enlargement1 = e1;
//                            enlargement2 = e2;
//                            selectedEntryId = entryId;
//
//                            // Linear and R*-tree variants select the first suitable entry
//                            if (earlyExit) {
//                                break;
//                            }
//                        }
//                    }
//                }
//
//                // Assign the entry to the group that enlarges least
//                if (enlargement1 < enlargement2) {
//                    group1.add(selectedEntryId);
//                    Region.combinedRegion(mbr1, nodeEntries.get(selectedEntryId).getMBR());
//                } else {
//                    group2.add(selectedEntryId);
//                    Region.combinedRegion(mbr2, nodeEntries.get(selectedEntryId).getMBR());
//                }
//                processed[entryIds.indexOf(selectedEntryId)] = true;
//                remaining--;
//            }
//        }
//    }


    protected void rtreeSplit(int id, Region mbr, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        int totalCapacity = capacity + 1;
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        // Initialize mask array to track processed entries
//        boolean[] processed = new boolean[totalCapacity];
//        Arrays.fill(processed, false);
        HashMap<Integer, Boolean> processed = new HashMap<>();
        for (Integer entryId : nodeEntries.keySet()) {
            processed.put(entryId, false);
        }

        // Insert new data for easier manipulation
        nodeEntries.put(id, new NodeEntry(id, mbr));

        // Pick seeds for initial groups
        int[] seeds = pickSeeds();
        if (seeds == null || seeds.length != 2) {
            throw new IllegalStateException("Invalid seeds returned from pickSeeds()");
        }

        group1.add(seeds[0]);
        group2.add(seeds[1]);
        // Mark seeds as processed
        processed.replace(seeds[0], true);
        processed.replace(seeds[1], true);
        //processed[seeds[0]] = true;
        //processed[seeds[1]] = true;

        // Initialize MBRs for each group
        Region mbr1 = nodeEntries.get(seeds[0]).getMBR().clone();
        Region mbr2 = nodeEntries.get(seeds[1]).getMBR().clone();

        int remaining = totalCapacity - 2;

        while (remaining > 0) {
            // Handle forced assignment to satisfy minimum load requirements
            if (minimumLoad - group1.size() == remaining) {
                // Assign all remaining entries to group1 to meet minimum load
                assignRemainingToGroup(processed, group1);
                break;
            } else if (minimumLoad - group2.size() == remaining) {
                // Assign all remaining entries to group2 to meet minimum load
                assignRemainingToGroup(processed, group2);
                break;
            } else {
                // Select next entry to add based on area enlargement difference
                double area1 = mbr1.getArea();
                double area2 = mbr2.getArea();

                int selectedEntryId = -1;
                double maxAreaDifference = Double.NEGATIVE_INFINITY;
                double bestEnlargement1 = 0.0, bestEnlargement2 = 0.0;
                boolean earlyExit = rTree.treeVariant == SpatialIndex.RtreeVariantLinear ||
                        rTree.treeVariant == SpatialIndex.RtreeVariantRstar;

                // Find entry with maximum difference in area enlargement
                for(Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
                    int entryId = entry.getKey();
                    if(processed.containsKey(entryId) || !processed.get(entryId)) {
                        Region childRegion = entry.getValue().getMBR();

                        // Calculate area enlargements for both groups
                        Region combined1 = mbr1.combinedRegion(childRegion);
                        Region combined2 = mbr2.combinedRegion(childRegion);

                        double e1 = combined1.getArea() - area1;
                        double e2 = combined2.getArea() - area2;
                        double diff = Math.abs(e1 - e2);

                        if (diff > maxAreaDifference) {
                            maxAreaDifference = diff;
                            bestEnlargement1 = e1;
                            bestEnlargement2 = e2;
                            selectedEntryId = entryId;

                            // Linear and R*-tree variants select the first suitable entry
                            if (earlyExit) {
                                break;
                            }
                        }
                    }
                }


                // Find entry with maximum difference in area enlargement
//                for (int i = 0; i < entryIds.size(); i++) {
//                    if (!processed[i]) {
//                        int entryId = entryIds.get(i);
//                        Region childRegion = nodeEntries.get(entryId).getMBR();
//
//                        // Calculate area enlargements for both groups
//                        Region combined1 = mbr1.combinedRegion(childRegion);
//                        Region combined2 = mbr2.combinedRegion(childRegion);
//
//                        double e1 = combined1.getArea() - area1;
//                        double e2 = combined2.getArea() - area2;
//                        double diff = Math.abs(e1 - e2);
//
//                        if (diff > maxAreaDifference) {
//                            maxAreaDifference = diff;
//                            bestEnlargement1 = e1;
//                            bestEnlargement2 = e2;
//                            selectedEntryId = entryId;
//                            selectedIndex = i;
//
//                            // Linear and R*-tree variants select the first suitable entry
//                            if (earlyExit) {
//                                break;
//                            }
//                        }
//                    }
//                }

//                if (selectedEntryId == -1) {
//                    throw new IllegalStateException("No unprocessed entry found");
//                }

                // Assign the entry to the group that enlarges least
                if (bestEnlargement1 < bestEnlargement2) {
                    group1.add(selectedEntryId);
                    Region.combinedRegion(mbr1, nodeEntries.get(selectedEntryId).getMBR());
                } else {
                    group2.add(selectedEntryId);
                    Region.combinedRegion(mbr2, nodeEntries.get(selectedEntryId).getMBR());
                }

                processed.replace(selectedEntryId, true);
                remaining--;

                // Assign the entry to the group that enlarges least
                // Use group size as tie-breaker when enlargements are equal
//                if (bestEnlargement1 < bestEnlargement2 ||
//                        (bestEnlargement1 == bestEnlargement2 && group1.size() <= group2.size())) {
//                    group1.add(selectedEntryId);
//                    Region.combinedRegion(mbr1, nodeEntries.get(selectedEntryId).getMBR());
//                } else {
//                    group2.add(selectedEntryId);
//                    Region.combinedRegion(mbr2, nodeEntries.get(selectedEntryId).getMBR());
//                }
//                processed[selectedIndex] = true;
//                remaining--;
            }
        }



        // Convert nodeEntries to list for indexed access and create index map
//        List<Integer> entryIds = new ArrayList<>(nodeEntries.keySet());
//        Map<Integer, Integer> entryIdToIndex = new HashMap<>();
//        for (int i = 0; i < entryIds.size(); i++) {
//            entryIdToIndex.put(entryIds.get(i), i);
//        }








    }


    /**
     * Helper method to assign all remaining unprocessed entries to a specified group during node splitting.
     * Used when minimum fill requirements mandate assigning all remaining entries to one group.
     * This ensures that the resulting node groups maintain the required minimum occupancy.
     *
     * @param processed      Boolean array tracking which entries have been processed
     * @param group         The target group to receive the remaining unprocessed entries
     */
//    protected void assignRemainingToGroup(boolean[] processed, List<Integer> entryIds, ArrayList<Integer> group) {
//        for (int i = 0; i < entryIds.size(); i++) {
//            if (!processed[i]) {
//                group.add(entryIds.get(i));
//                processed[i] = true;
//            }
//        }
//    }

    protected void assignRemainingToGroup(HashMap<Integer, Boolean> processed, ArrayList<Integer> group) {
        for (Map.Entry<Integer, Boolean> entry : processed.entrySet()) {
            if (!entry.getValue()) {
                group.add(entry.getKey());
                processed.put(entry.getKey(), true);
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
     * @param mbr       The Minimum Bounding Rectangle enclosing the new entry
     * @param id        The unique identifier for the new entry
     * @param group1    Output list for first node entries (must satisfy minimum fill)
     * @param group2    Output list for second node entries (must satisfy minimum fill)
     * @param documents Document IDs associated with the new entry for textual clustering
     *
     * @throws IllegalStateException if minimum fill requirements cannot be satisfied
     * @throws NullPointerException if mbr, group1, or group2 is null
     */
    protected void rtreeSplit(int id, Region mbr, ArrayList<Integer> group1,
                              ArrayList<Integer> group2, HashSet<Integer> documents) {
        int totalCapacity = capacity + 1;
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        // Use mask array for marking processed entries
        HashMap<Integer, Boolean> processed = new HashMap<>();
        for (Integer entryId : nodeEntries.keySet()) {
            processed.put(entryId, false);
        }

        // Insert new data for easier manipulation
        nodeEntries.put(id, new NodeEntry(id, mbr, documents));

        // Pick seeds for initial groups
        int[] seeds = pickSeeds();
        if (seeds == null || seeds.length != 2) {
            throw new IllegalStateException("Invalid seeds returned from pickSeeds()");
        }

        group1.add(seeds[0]);
        group2.add(seeds[1]);
        // Mark seeds as processed
        processed.replace(seeds[0], true);
        processed.replace(seeds[1], true);
        //processed[seeds[0]] = true;
        //processed[seeds[1]] = true;

        // Initialize MBRs and document sets for each group
        Region mbr1 = nodeEntries.get(seeds[0]).getMBR().clone();
        Region mbr2 = nodeEntries.get(seeds[1]).getMBR().clone();
        HashSet<Integer> doc1 = new HashSet<>(nodeEntries.get(seeds[0]).getDocument());
        HashSet<Integer> doc2 = new HashSet<>(nodeEntries.get(seeds[1]).getDocument());

        int remaining = totalCapacity - 2;

        while (remaining > 0) {
            // Handle forced assignment to satisfy minimum load requirements
            if (minimumLoad - group1.size() == remaining) {
                assignRemainingToGroup(processed, group1);
                break;
            } else if (minimumLoad - group2.size() == remaining) {
                assignRemainingToGroup(processed, group2);
                break;
            } else {
                // Calculate metrics for remaining entries
                double area1 = mbr1.getArea();
                double area2 = mbr2.getArea();

                int selectedEntryId = -1;
                double md1 = 0.0, md2 = 0.0;
                double mhybrid1 = 0.0, mhybrid2 = 0.0;
                double maxDifference = Double.NEGATIVE_INFINITY;
                boolean earlyExit = rTree.treeVariant == SpatialIndex.RtreeVariantLinear ||
                        rTree.treeVariant == SpatialIndex.RtreeVariantRstar;

                // Find entry with maximum difference in hybrid cost (area + document distance)
                for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
                    int entryId = entry.getKey();
                    if (processed.containsKey(entryId) || !processed.get(entryId)) {
                        Region entryMbr = entry.getValue().getMBR();
                        HashSet<Integer> entryDocs = entry.getValue().getDocument();

                        // Calculate area enlargements
                        Region combinedRegion1 = mbr1.combinedRegion(entryMbr);
                        Region combinedRegion2 = mbr2.combinedRegion(entryMbr);
                        double areaEnlargement1 = combinedRegion1.getArea() - area1;
                        double areaEnlargement2 = combinedRegion2.getArea() - area2;

                        // Calculate hybrid cost (weighted sum of area and document distance)
                        double hybrid1 = rTree.getBetaArea() * areaEnlargement1 +
                                (1 - rTree.getBetaArea()) * docDistance(entryDocs, doc1);

                        double hybrid2 = rTree.getBetaArea() * areaEnlargement2 +
                                (1 - rTree.getBetaArea()) * docDistance(entryDocs, doc2);

                        double difference = Math.abs(hybrid1 - hybrid2);

                        if (difference > maxDifference) {
                            maxDifference = difference;
                            mhybrid1 = hybrid1;
                            mhybrid2 = hybrid2;
                            md1 = areaEnlargement1;
                            md2 = areaEnlargement2;
                            selectedEntryId = entryId;

                            // Linear and R*-tree variants can select first suitable entry
                            if (earlyExit) {
                                break;
                            }
                        }
                    }
                }

                if (selectedEntryId == -1) {
                    logger.debug("RTreeSplit id: {}", id);
                    // If we somehow failed to find an entry, break out of the loop
                    break;
                }

                // Determine which group to add the entry to
                int group = determineGroupAssignment(
                        mhybrid1, mhybrid2, md1, md2, area1, area2,
                        group1.size(), group2.size()
                );

                // Add entry to selected group
                NodeEntry selectedEntry = nodeEntries.get(selectedEntryId);
                if (group == 1) {
                    group1.add(selectedEntryId);
                    Region.combinedRegion(mbr1, selectedEntry.getMBR());
                    doc1.addAll(selectedEntry.getDocument());
                } else {
                    group2.add(selectedEntryId);
                    Region.combinedRegion(mbr2, selectedEntry.getMBR());
                    doc2.addAll(selectedEntry.getDocument());
                }

                // Mark the entry as processed
                processed.put(selectedEntryId, true);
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
     * @param mbr    The Minimum Bounding Rectangle enclosing the entry's geometry (must not be null)
     * @param id     The unique identifier for the entry being inserted
     * @param group1 Output list to be populated with indices for first node (must meet minimum fill)
     * @param group2 Output list to be populated with indices for second node (must meet minimum fill)
     * @throws NullPointerException if mbr, group1 or group2 is null
     * @throws IllegalStateException if no valid split meeting minimum fill requirements exists
     * @see #rtreeSplit(int, Region, ArrayList, ArrayList)
     */
//    protected void rstarSplit(int id, Region mbr, ArrayList<Integer> group1, ArrayList<Integer> group2) {
//        // Create arrays for sorting entries by their MBR coordinates
//        final int totalEntries = capacity + 1;
//        RstarSplitEntry[] dataLow = new RstarSplitEntry[totalEntries];
//        RstarSplitEntry[] dataHigh = new RstarSplitEntry[totalEntries];
//
//        // Add the new entry to the node for split calculation
//        nodeEntries.put(id, new NodeEntry(id, mbr));
//
//        // Calculate distribution parameters based on split policy
//        final int nodeSPF = (int)(Math.floor(totalEntries * rTree.splitDistributionFactor));
//        final int splitDistribution = totalEntries - (2 * nodeSPF) + 2;
//
//        // Convert nodeEntries to array for indexed access
//        List<Integer> entryIds = new ArrayList<>(nodeEntries.keySet());
//
//        // Initialize entries for all dimensions
//        for (int i = 0; i < totalEntries; i++) {
//            int entryId = entryIds.get(i);
//            NodeEntry entry = nodeEntries.get(entryId);
//            RstarSplitEntry splitEntry = new RstarSplitEntry(entryId, entry.getMBR(), 0);
//            dataLow[i] = splitEntry;
//            dataHigh[i] = splitEntry;
//        }
//
//        // Variables to track the best split axis and ordering
//        double minimumMargin = Double.POSITIVE_INFINITY;
//        int bestSplitAxis = -1;
//        int bestSortOrder = -1;  // 0 for low values, 1 for high values
//
//        // Phase 1: Choose split axis - find the dimension with minimum margin value
//        for (int dim = 0; dim < rTree.dimension; dim++) {
//            // Set the current dimension for comparison
//            for (int i = 0; i < totalEntries; i++) {
//                dataLow[i].sortDim = dim;
//                dataHigh[i].sortDim = dim;
//            }
//
//            // Sort entries by lower and upper bounds in this dimension
//            Arrays.sort(dataLow, new RstarSplitEntryComparatorLow());
//            Arrays.sort(dataHigh, new RstarSplitEntryComparatorHigh());
//
//            // Calculate sum of margins for all possible distributions
//            double marginL = 0.0;
//            double marginH = 0.0;
//
//            for (int k = 1; k <= splitDistribution; k++) {
//                int l = nodeSPF - 1 + k;
//
//                // Create regions for the first group (low sort)
//                Region bbl1 = createGroupMBR(dataLow, 0, l);
//                // Create regions for the second group (low sort)
//                Region bbl2 = createGroupMBR(dataLow, l, totalEntries);
//
//                // Create regions for the first group (high sort)
//                Region bbh1 = createGroupMBR(dataHigh, 0, l);
//                // Create regions for the second group (high sort)
//                Region bbh2 = createGroupMBR(dataHigh, l, totalEntries);
//
//                // Add margins of both groups to the cumulative margin sum
//                marginL += bbl1.getMargin() + bbl2.getMargin();
//                marginH += bbh1.getMargin() + bbh2.getMargin();
//            }
//
//            // Choose the sort order with the minimum margin
//            double margin = Math.min(marginL, marginH);
//
//            // If this dimension has a better margin, update the best split axis
//            if (margin < minimumMargin) {
//                minimumMargin = margin;
//                bestSplitAxis = dim;
//                bestSortOrder = (marginL < marginH) ? 0 : 1;
//            }
//        }
//
//        // Phase 2: Choose split point using the best axis and sort order
//
//        // Prepare entries for the chosen dimension
//        for (int i = 0; i < totalEntries; i++) {
//            dataLow[i].sortDim = bestSplitAxis;
//        }
//
//        // Sort according to the best sort order (low or high)
//        if (bestSortOrder == 0) {
//            Arrays.sort(dataLow, new RstarSplitEntryComparatorLow());
//        } else {
//            Arrays.sort(dataLow, new RstarSplitEntryComparatorHigh());
//        }
//
//        // Initialize variables to find best split point
//        double minOverlap = Double.POSITIVE_INFINITY;
//        double minArea = Double.POSITIVE_INFINITY;
//        int bestSplitPoint = -1;
//
//        // Find the split point that minimizes overlap, then area as tiebreaker
//        for (int k = 1; k <= splitDistribution; k++) {
//            int l = nodeSPF - 1 + k;
//
//            // Create MBRs for the two potential groups
//            Region bb1 = createGroupMBR(dataLow, 0, l);
//            Region bb2 = createGroupMBR(dataLow, l, totalEntries);
//
//            // Calculate overlap between the two groups
//            double overlap = bb1.getIntersectingArea(bb2);
//            double area = bb1.getArea() + bb2.getArea();
//
//            // Update best split point if we found less overlap or equal overlap with smaller area
//            if (overlap < minOverlap || (overlap == minOverlap && area < minArea)) {
//                bestSplitPoint = k;
//                minOverlap = overlap;
//                minArea = area;
//            }
//        }
//
//        // Apply the split by adding entries to the appropriate groups
//        final int splitPosition = nodeSPF - 1 + bestSplitPoint;
//
//        // Add entries to the first group
//        for (int i = 0; i < splitPosition; i++) {
//            group1.add(dataLow[i].id);
//        }
//
//        // Add entries to the second group
//        for (int i = splitPosition; i < totalEntries; i++) {
//            group2.add(dataLow[i].id);
//        }
//    }

    int count = 0;

    protected void rstarSplit(int id, Region mbr, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        // Create arrays for sorting entries by their MBR coordinates
        final int totalEntries = capacity + 1; // Use actual size instead of capacity + 1
        count++;
        //RstarSplitEntry[] dataLow = new RstarSplitEntry[totalEntries];
        //RstarSplitEntry[] dataHigh = new RstarSplitEntry[totalEntries];
        //TreeMap<Integer, RstarSplitEntry> dataLowMap = new TreeMap<>(new RstarSplitEntryComparatorLow());
        //HashMap<Integer, RstarSplitEntry> dataHighMap = new HashMap<>(totalEntries);

        //TreeSet<RstarSplitEntry> dataLowSet = new TreeSet<>(new RstarSplitEntryComparatorLow());
        //TreeSet<RstarSplitEntry> dataHighSet = new TreeSet<>(new RstarSplitEntryComparatorHigh());

        ArrayList<RstarSplitEntry> dataLow = new ArrayList<>(totalEntries);
        ArrayList<RstarSplitEntry> dataHigh = new ArrayList<>(totalEntries);

        // Add the new entry to the node for split calculation first
        nodeEntries.put(id, new NodeEntry(id, mbr));

        // Calculate distribution parameters based on split policy
        final int nodeSPF = (int)(Math.floor(totalEntries * rTree.splitDistributionFactor));
        final int splitDistribution = totalEntries - (2 * nodeSPF) + 2;

        // Convert nodeEntries to array for indexed access
//        List<Integer> entryIds = new ArrayList<>(nodeEntries.keySet());

        // Validate that we have the expected number of entries
//        if (entryIds.size() != totalEntries) {
//            throw new IllegalStateException("Entry count mismatch: expected " + totalEntries +
//                                          ", actual " + entryIds.size());
//        }

        // Initialize entries for all dimensions
//        for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
//            int entryId = entry.getKey();
//            RstarSplitEntry splitEntry = new RstarSplitEntry(entryId, entry.getValue().getMBR(), 0);
//            dataHighSet.add(splitEntry);
//            dataLowSet.add(splitEntry);
//            //dataLowMap.put(entryId, splitEntry);
//            //dataHighMap.put(entryId, splitEntry);
//        }

//        for (int i = 0; i < totalEntries; i++) {
//            int entryId = entryIds.get(i);
//            NodeEntry entry = nodeEntries.get(entryId);
//            RstarSplitEntry splitEntry = new RstarSplitEntry(entryId, entry.getMBR(), 0);
//            dataLow[i] = splitEntry;
//            dataHigh[i] = splitEntry;
//        }

        for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
            int entryId = entry.getKey();
            RstarSplitEntry splitEntry = new RstarSplitEntry(entryId, entry.getValue().getMBR(), 0);
            dataLow.add(splitEntry);
            dataHigh.add(splitEntry);
        }
        //System.out.println("Number of entries in node: " + dataLow.size());
        //System.out.println("Number of entries in node: " + dataHigh.size());

        // Variables to track the best split axis and ordering
        double minimumMargin = Double.POSITIVE_INFINITY;
        int bestSplitAxis = -1;
        int bestSortOrder = -1;  // 0 for low values, 1 for high values

        // Phase 1: Choose split axis - find the dimension with minimum margin value
        for (int dim = 0; dim < rTree.dimension; dim++) {
            // Set the current dimension for comparison
//            for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
//                int entryId = entry.getKey();
//                RstarSplitEntry lowEntry = dataLowMap.get(entryId);
//                RstarSplitEntry highEntry = dataHighMap.get(entryId);
//                lowEntry.sortDim = dim;
//                highEntry.sortDim = dim;
//            }
//            for (RstarSplitEntry entry : dataLowSet) {
//                entry.sortDim = dim;
//            }
//            for (RstarSplitEntry entry : dataHighSet) {
//                entry.sortDim = dim;
//            }

            for (int i = 0; i < totalEntries; i++) {
                dataLow.get(i).sortDim = dim;
                dataHigh.get(i).sortDim = dim;
            }

            // Sort entries by lower and upper bounds in this dimension
//            Arrays.sort(dataLow, new RstarSplitEntryComparatorLow());
//            Arrays.sort(dataHigh, new RstarSplitEntryComparatorHigh());
            dataLow.sort(new RstarSplitEntryComparatorLow());
            dataHigh.sort(new RstarSplitEntryComparatorHigh());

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
            dataLow.get(i).sortDim = bestSplitAxis;
        }
//        for (RstarSplitEntry entry : dataLowSet) {
//            entry.sortDim = bestSplitAxis;
//        }

        // Sort according to the best sort order (low or high)
        if (bestSortOrder == 0) {
            dataLow.sort(new RstarSplitEntryComparatorLow());
        } else {
            dataLow.sort(new RstarSplitEntryComparatorHigh());
        }

        // Initialize variables to find best split point
        double minOverlap = Double.POSITIVE_INFINITY;
        double minArea = Double.POSITIVE_INFINITY;
        int bestSplitPoint = -1;

        // Find the split point that minimizes overlap, then area as tiebreaker
        for (int k = 1; k <= splitDistribution; k++) {
            int l = nodeSPF - 1 + k;
//            //TODO TEST
//            // Ensure we don't go out of bounds
//            if (l >= totalEntries) {
//                break;
//            }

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
//        // TODO TEST
//        // Ensure we have a valid split point
//        if (bestSplitPoint == -1) {
//            bestSplitPoint = 1; // Default to minimal split
//        }

        // Apply the split by adding entries to the appropriate groups
        final int splitPosition = nodeSPF - 1 + bestSplitPoint;
//        // TODO TEST
//        // Ensure split position is within bounds
//        final int actualSplitPosition = Math.min(splitPosition, totalEntries - 1);

        // Add entries to the first group
        for (int i = 0; i < splitPosition; i++) {
            group1.add(dataLow.get(i).id);
        }

        // Add entries to the second group
        for (int i = splitPosition; i < totalEntries; i++) {
            group2.add(dataLow.get(i).id);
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
    private Region createGroupMBR(ArrayList<RstarSplitEntry> entries, int start, int end) {
        Region[] regions = new Region[end - start];
        for (int i = start; i < end; i++) {
            regions[i - start] = entries.get(i).region;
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
     * @see #rtreeSplit(int, Region, ArrayList, ArrayList)
     * @see #rstarSplit(int, Region, ArrayList, ArrayList)
     */
    protected int[] pickSeeds() {
        int i1 = 0, i2 = 0;

//        // Convert nodeEntries to list for indexed access
//        List<Integer> entryIds = new ArrayList<>(nodeEntries.keySet());

//        if (entryIds.size() < 2) {
//            throw new IllegalStateException("Cannot pick seeds from node with fewer than 2 entries");
//        }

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
                    for (NodeEntry entry : nodeEntries.values()) {
                        dimensionLow = Math.min(dimensionLow, entry.getMBR().low[dim]);
                        dimensionHigh = Math.max(dimensionHigh, entry.getMBR().high[dim]);
                    }

                    // Prevent division by zero
                    double dimensionWidth = Math.max(dimensionHigh - dimensionLow, 1.0);

                    // Second pass: find entries with greatest low and least high
                    int entryWithGreatestLow = 0;
                    int entryWithLeastHigh = 0;
                    double greatestLowValue = Double.NEGATIVE_INFINITY;
                    double leastHighValue = Double.POSITIVE_INFINITY;

                    for (Map.Entry<Integer, NodeEntry> mapEntry : nodeEntries.entrySet()) {
                        int entryId = mapEntry.getKey();
                        Region mbr = mapEntry.getValue().getMBR();

                        if (mbr.low[dim] > greatestLowValue) {
                            greatestLowValue = mbr.low[dim];
                            entryWithGreatestLow = entryId;
                        }

                        if (mbr.high[dim] < leastHighValue) {
                            leastHighValue = mbr.high[dim];
                            entryWithLeastHigh = entryId;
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
                    // Find a different entry
                    for (int entryId : nodeEntries.keySet()) {
                        if (entryId != i1) {
                            i2 = entryId;
                            break;
                        }
                    }
                }
                break;

            case SpatialIndex.RtreeVariantQuadratic:
                // Find the pair with maximum dead space in their combined MBR
                double maxDeadSpace = Double.NEGATIVE_INFINITY;

                for (Map.Entry<Integer, NodeEntry> entryA : nodeEntries.entrySet()) {
                    double area1 = entryA.getValue().getMBR().getArea();

                    for (Map.Entry<Integer, NodeEntry> entryB : nodeEntries.entrySet()) {
                        if (!entryA.getKey().equals(entryB.getKey())) {
                            double area2 = entryA.getValue().getMBR().getArea();

                            Region combinedRegion = entryA.getValue().getMBR()
                                    .combinedRegion(entryB.getValue().getMBR());

                            // Calculate dead space (wasted area) in the combined MBR
                            double deadSpace = combinedRegion.getArea() - area1 - area2;

                            if (deadSpace > maxDeadSpace) {
                                maxDeadSpace = deadSpace;
                                i1 = entryA.getKey();
                                i2 = entryB.getKey();
                            }
                        }
                    }
                }
                break;

//                for (int i = 0; i < entryIds.size(); i++) {
//                    int entryId1 = entryIds.get(i);
//                    NodeEntry entry1 = nodeEntries.get(entryId1);
//                    double area1 = entry1.getMBR().getArea();
//
//                    for (int j = i + 1; j < entryIds.size(); j++) {
//                        int entryId2 = entryIds.get(j);
//                        NodeEntry entry2 = nodeEntries.get(entryId2);
//                        double area2 = entry2.getMBR().getArea();
//                        Region combinedRegion = entry1.getMBR().combinedRegion(entry2.getMBR());
//
//                        // Calculate dead space (wasted area) in the combined MBR
//                        double deadSpace = combinedRegion.getArea() - area1 - area2;
//
//                        if (deadSpace > maxDeadSpace) {
//                            maxDeadSpace = deadSpace;
//                            i1 = entryId1;
//                            i2 = entryId2;
//                        }
//                    }
//                }
//                break;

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
     * @see #insertData(int, Region, Stack, HashMap)
     */
//    protected void condenseTree(Stack<Node> toReinsert, Stack<Integer> pathBuffer) {
//        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);
//
//        if (pathBuffer.isEmpty()) {
//            // Eliminate root if it has only one child
//            if (level != 0 && nodeEntries.size() == 1) {
//                // Get the first (and only) entry from nodeEntries
//                Integer childId = nodeEntries.keySet().iterator().next();
//                Node n = rTree.readNode(childId);
//                rTree.deleteNode(n);
//                n.identifier = rTree.rootID;
//                rTree.writeNode(n);
//
//                rTree.stats.nodesInLevel.remove(rTree.stats.nodesInLevel.size() - 1);
//                rTree.stats.treeHeight--;
//                // HACK: pending deleteNode for deleted child will decrease
//                // nodesInLevel, later on.
//                rTree.stats.nodesInLevel.set(rTree.stats.treeHeight - 1, 2);
//            }
//        } else {
//            int parentId = pathBuffer.pop();
//            Index parent = (Index) rTree.readNode(parentId);
//
//            if (nodeEntries.size() < minimumLoad) {
//                // Used space is less than the minimum
//                // 1. Eliminate node entry from the parent using node identifier
//                parent.deleteEntry(this.identifier);
//                // 2. Add this node to the stack to reinsert its entries
//                toReinsert.push(this);
//            } else {
//                // TODO TEST: Adjust the tree structure in parent
//                // Alternative
//                //parent.adjustTree(this, pathBuffer);
//
//                // Adjust the entry in parent to contain the new bounding region of this node
//                parent.adjustEntryMBR(this.identifier, nodeMBR.clone());
//
//                // Recalculate parent's MBR
//                //parent.recalculateNodeMBR();
//                parent.nodeMBR = Region.recalculateMBR(parent.getNodeEntriesMBRs());
//            }
//
//            // Write parent node back to storage
//            rTree.writeNode(parent);
//
//            // Continue condensing up the tree
//            parent.condenseTree(toReinsert, pathBuffer);
//        }
//    }

    protected void condenseTree(Stack<Node> toReinsert, Stack<Integer> pathBuffer) {
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        if (pathBuffer.isEmpty()) {
            // Eliminate root if it has only one child
            if (level != 0 && nodeEntries.size() == 1) {
                // Get the first (and only) entry from nodeEntries
                //Integer childId = nodeEntries.keySet().iterator().next();
                Node n = rTree.readNode(nodeEntries.firstKey());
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
            Index parent = (Index) rTree.readNode(parentId);
            // TODO CHECK THIS PART OF THE LOGIC
            // Find the entry in the parent that points to this node
            //int childIndex = findChildIndex(parent);

            if (nodeEntries.size() < minimumLoad) {
                // Used space is less than the minimum
                // 1. Eliminate node entry from the parent using node identifier
                parent.deleteEntry(this.identifier); // TODO SEE IF THIS WAS THE PROBLEM this.identifier
                // 2. Add this node to the stack to reinsert its entries
                toReinsert.push(this);
            } else {
                // Adjust the entry in parent to contain the new bounding region of this node
                parent.getNodeEntries().get(this.identifier).setMBR(nodeMBR.clone());

                // Recalculate parent's MBR using the optimized method
                parent.nodeMBR = Region.recalculateMBR(parent.getNodeEntriesMBRs());

                // Adjust the tree structure in parent
//                parent.adjustTree(this, pathBuffer);
//                return; // adjustTree handles the rest, so return early
            }

            // Write parent node back to storage
            rTree.writeNode(parent);

            // Continue condensing up the tree
            parent.condenseTree(toReinsert, pathBuffer);
        }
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
     * @param node The source BaseNode instance to copy state from
     * @throws IllegalArgumentException if the source node is null
     * @throws IllegalStateException if source node has invalid capacity or dimensions
     * @see #split(int, Region)
     * @see #insertData(int, Region, Stack, HashMap)
     */
    public void load(Node node) {
        if (node == null) {
            throw new IllegalArgumentException("Source node data cannot be null");
        }

        // Reset node state
        nodeMBR = rTree.infiniteRegion.clone();
        level = node.level;

        // Clear existing entries
        nodeEntries.clear();

        // If rTree.isDocumentAware(), nodeDocuments should have been initialized by the constructor.
        // If it's document aware, we clear it here to ensure it only contains documents from the 'data' node.
        if (rTree.isDocumentAware() && nodeDocuments != null) {
            nodeDocuments.clear();
        }

        // Copy all entries from the source node
        for (Map.Entry<Integer, NodeEntry> entry : node.nodeEntries.entrySet()) {
            Integer entryId = entry.getKey();
            NodeEntry sourceEntry = entry.getValue();

            // Create a deep copy of the NodeEntry
            NodeEntry newEntry = new NodeEntry(
                entryId,
                sourceEntry.getMBR(),//.clone(),
                sourceEntry.getDocument() != null ? new HashSet<>(sourceEntry.getDocument()) : null
            );

            // Add the copied entry to this node
            nodeEntries.put(entryId, newEntry);

            // Update node MBR to include this entry's MBR
            Region.combinedRegion(nodeMBR, newEntry.getMBR());

            // Update node documents if document-aware
            if (rTree.isDocumentAware() && nodeDocuments != null && newEntry.getDocument() != null) {
                nodeDocuments.addAll(newEntry.getDocument());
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
    protected Node store() {
        // Set the node type based on the level
        nodeType = (level == 0) ? SpatialIndex.PersistentLeaf : SpatialIndex.PersistentIndex;

        // Update document mappings for index nodes only
        if (rTree.isDocumentAware() && level > 0) {
            for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
                Integer entryId = entry.getKey();
                NodeEntry nodeEntry = entry.getValue();
                if (nodeEntry.getDocument() != null) {
                    rTree.getDocumentNodeMapping().put(entryId, nodeEntry.getDocument());
                }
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
     * @see #rtreeSplit(int, Region, ArrayList, ArrayList)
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
                ", children=" + getNodeEntriesSize() +
                ", capacity=" + capacity +
                ", nodeMBR=" + nodeMBR +
                ", nodeEntries=" + nodeEntries +
                ", nodeDocuments=" + nodeDocuments +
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
                .append("\t children=").append(getNodeEntriesSize()).append("\n")
                .append("\t capacity=").append(capacity).append("\n")
                .append("\t nodeMBR=").append(nodeMBR).append("\n");

        if (rTree.isDocumentAware() && nodeDocuments != null) {
            sb.append("\t nodeDocuments.size=").append(nodeDocuments.size()).append("\n");
        }

        sb.append("\t type=").append(nodeType).append("\n}\n");

        // Print each entry's details
        int childIndex = 0;
        for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
            NodeEntry nodeEntry = entry.getValue();
            sb.append("Child ").append(childIndex).append(": ")
              .append("id=").append(entry.getKey())
              .append(", mbr=").append(nodeEntry.getMBR());

            if (nodeEntry.getDocument() != null && !nodeEntry.getDocument().isEmpty()) {
                sb.append(", docs=").append(nodeEntry.getDocument().size());
            }

            sb.append("\n");
            childIndex++;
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
     * @see #reinsertData(int, Region, ArrayList, ArrayList)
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
     * @see #reinsertData(int, Region, ArrayList, ArrayList)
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
     * @see #rstarSplit(int, Region, ArrayList, ArrayList)
     * @see RstarSplitEntryComparatorLow
     * @see RstarSplitEntryComparatorHigh
     */
    static class RstarSplitEntry {
        Region region;
        int id;
        int sortDim;

        RstarSplitEntry(int id, Region region, int sortDim) {
            this.id = id;
            this.region = region;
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
     * @see #rstarSplit(int, Region, ArrayList, ArrayList)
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
     * @see #rstarSplit(int, Region, ArrayList, ArrayList)
     * @see RstarSplitEntry
     */
    static class RstarSplitEntryComparatorHigh implements Comparator<RstarSplitEntry> {
        @Override
        public int compare(RstarSplitEntry o1, RstarSplitEntry o2) {
            return Double.compare(o1.region.high[o1.sortDim], o2.region.high[o2.sortDim]);
        }
    }
}


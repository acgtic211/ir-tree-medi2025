package org.ual.spatialindex.rtreebase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.spatialindex.*;

import java.util.*;
import java.util.stream.Collectors;

/**
  * Node is an abstract class that implements the INode interface.
  * It serves as a foundation for R-tree nodes, providing common properties and methods
  * for both leaf and index nodes in the R-tree structure.
  *
  * <p>Key characteristics:
  * <ul>
  *   <li>Supports spatial indexing through minimum bounding rectangles (MBRs)</li>
  *   <li>Maintains node hierarchy with parent-child relationships</li>
  *   <li>Handles both leaf nodes (containing actual data) and index nodes (internal structure)</li>
  *   <li>Implements R*-tree optimizations for improved query performance</li>
  *   <li>Supports document-aware operations for text-based spatial queries</li>
  * </ul>
  *
  * <p>Node types:
  * <ul>
  *   <li>Leaf nodes (level 0): Store actual spatial data entries and associated documents</li>
  *   <li>Index nodes (level > 0): Maintain tree structure and aggregate document information</li>
  * </ul>
  */
public abstract class Node implements INode {
    //==========================================================================================
    //====================================== Class Fields ======================================
    //==========================================================================================

    // Core node properties
    protected AbstractRTree rTree;                  // Parent of all nodes
    protected int identifier = -1;                  // The unique ID of this node
    protected int level = -1;                       // The level of the node in the tree (leaves at 0)
    protected int nodeType = 0;                     // The node type (leaf or index)

    // Node capacity
    protected int capacity = -1;                    // Specifies the node capacity

    // Spatial data structures
    protected Region nodeMBR;                       // The minimum bounding region for all data

    // Node data management
    TreeMap<Integer, NodeEntry> nodeEntries;        // Map of node entries, where key is entry ID and value is NodeEntry object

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

    private static final Logger logger = LogManager.getLogger(Node.class);  // Logger for this class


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

    //==========================================================================================
    //================================ Document Management =====================================
    //==========================================================================================


    public HashSet<Integer> getNodeEntryDocumentSet(int entryId) {
        NodeEntry entry = nodeEntries.get(entryId);
        if (entry == null) {
            throw new IllegalArgumentException("Entry with ID " + entryId + " not found in node.");
        }
        return entry.getDocument(); // Returns the document set associated with this entry
    }

    public HashSet<Integer> getNodeDocuments() {
        return nodeDocuments;
    }

    //==========================================================================================
    //======================================= Internals ========================================
    //==========================================================================================

    /**
      * Constructs a new node in the R-tree structure.
      * The constructor initializes node properties and allocates storage structures for managing entries.
      * It sets up the node's core attributes and initializes the nodeEntries TreeMap for efficient
      * entry management by ID.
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

        this.nodeEntries = new TreeMap<>(); // Initialize the node entries map

        // Initialize document tracking structures if this is a document-aware R-tree variant
        if (rTree.isDocumentAware()) {
            this.nodeDocuments = new HashSet<>();
        } else {
            this.nodeDocuments = null;
        }
    }

    /**
     * Inserts a new entry into the node with its associated MBR.
     * This method is used for both leaf and index nodes to add spatial entries.
     * It checks if the node has room for the new entry and updates the node's
     * Minimum Bounding Rectangle (MBR) accordingly.
     *
     * @param id  The unique identifier for this entry (must be non-negative)
     * @param mbr The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry
     *            (must not be null and must match the tree's dimensionality)
     * @throws IllegalStateException if the node has reached its capacity (children >= capacity)
     * @throws NullPointerException if mbr is null
     * @throws IllegalArgumentException if id is negative
     */
    public void insertEntry(int id, Region mbr) {
        // Check if node has room for new entry
        if (nodeEntries.size() >= capacity) {
            throw new IllegalStateException("Node capacity exceeded");
        }

        nodeEntries.put(id, new NodeEntry(id, mbr)); // Store the entry with its MBR
        Region.combinedRegion(nodeMBR, mbr); // Expand node's MBR to include new entry
    }

    /**
     * Inserts a new entry into the node with its associated MBR and document set.
     * This method is used for both leaf and index nodes to add spatial entries
     * while also tracking associated documents for document-aware R-trees.
     *
     * @param id          The unique identifier for this entry (must be non-negative)
     * @param mbr         The Minimum Bounding Rectangle (MBR) that encloses the entry's geometry
     *                    (must not be null and must match the tree's dimensionality)
     * @param documents   A set of document IDs associated with this entry (can be null if not applicable)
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
     * Deletes an entry from the node by its unique identifier.
     * This method removes the specified entry and updates the node's
     * Minimum Bounding Rectangle (MBR) if necessary.
     *
     * <p>Note: If the deleted entry was the only one in the node, the MBR is reset to infinite bounds.
     * If the deleted entry touched the MBR boundaries, it triggers a recalculation of the MBR.
     *
     * @param entryId The unique identifier of the entry to delete (must be positive)
     * @throws IllegalArgumentException if no entry with the specified ID exists in this node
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


    /**
     * Inserts a new entry into the node, handling various cases based on the R-tree variant and node state.
     * This method implements the insertion logic for both standard R-trees and R*-trees, including:
     * <ul>
     *   <li>Direct insertion if space is available</li>
     *   <li>Forced reinsertions for R*-tree variants</li>
     *   <li>Node splitting when capacity is exceeded</li>
     * </ul>
     *
     * @param id The unique identifier for the entry (must be non-negative)
     * @param mbr The Minimum Bounding Rectangle of the entry (must not be null)
     * @param pathBuffer Stack containing the path from root to current node
     * @param overflowTable Tracks reinsertion attempts per level
     * @return true if tree structure was modified (split or reinsertions), false if entry was added without changes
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
     * Handles reinsertion of entries in an R*-tree when a node overflows.
     * This method implements the R*-tree reinsertion strategy, which redistributes
     * entries between nodes to minimize overlap and improve spatial distribution.
     *
     * <p>The process involves:
     * <ol>
     *   <li>Identifying entries to reinsert based on their MBRs</li>
     *   <li>Creating new node entries for reinserted data</li>
     *   <li>Updating the current node with remaining entries</li>
     *   <li>Recalculating the MBR for the current node</li>
     *   <li>Reinserting removed entries into the tree</li>
     * </ol>
     *
     * @param id The unique identifier for the entry being inserted (must be non-negative)
     * @param mbr The Minimum Bounding Rectangle of the entry (must not be null)
     * @param pathBuffer Stack containing the path from root to current node
     * @param overflowTable Tracks reinsertion attempts per level
     * @return true if reinsertion was successful, false if no changes were made
     */
    private boolean handleRStarReinsert(int id, Region mbr, Stack<Integer> pathBuffer, HashMap<Integer, Boolean> overflowTable) {
        // Determine which entries to reinsert and which to keep
        ArrayList<Integer> reinsertList = new ArrayList<>();
        ArrayList<Integer> keepList = new ArrayList<>();
        reinsertData(id, mbr, reinsertList, keepList);

        // Create a new Map for entries to be reinserted
        TreeMap<Integer, NodeEntry> reinsertNodeEntries = new TreeMap<>();

        // Create a Map for entries to keep
        TreeMap<Integer, NodeEntry> keepNodeEntries = new TreeMap<>();

        // Copy data for entries to be reinserted
        for (int entryId : reinsertList) {
            // Store the entry in the reinsert map
            reinsertNodeEntries.put(entryId, nodeEntries.get(entryId));
        }

        // Copy data for entries to keep
        for (int entryId : keepList) {
            // Store the entry in the keep map
            keepNodeEntries.put(entryId, nodeEntries.get(entryId));
        }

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

        return true;
    }


    /**
      * Recalculates the node's Minimum Bounding Rectangle (MBR) to tightly enclose all entries.
      * This method iterates through all child entries and computes the smallest possible
      * bounding box by finding the minimum and maximum coordinates in each dimension.
      *
      * <p>The method is invoked when:
      * <ul>
      *   <li>An entry is deleted that touches the node's MBR boundary</li>
      *   <li>Nodes are consolidated during R-tree maintenance</li>
      *   <li>The node's spatial structure has been modified</li>
      * </ul>
      *
      * <p>Implementation steps:
      * <ol>
      *   <li>Sets MBR bounds to infinity for each dimension</li>
      *   <li>Scans all child entries to find extremes</li>
      *   <li>Adjusts MBR coordinates to contain all entries</li>
      * </ol>
      *
      * @see #deleteEntry(int)
      * @see #condenseTree(Stack, Stack)
      */
    protected void recalculateNodeMBR() {
        // Reset MBR boundaries
        for (int dim = 0; dim < rTree.dimension; dim++) {
            nodeMBR.setLow(dim, Double.POSITIVE_INFINITY);
            nodeMBR.setHigh(dim, Double.NEGATIVE_INFINITY);
        }

        // Rebuild MBR from remaining entries
        for (NodeEntry entry : nodeEntries.values()) {
            Region entryMBR = entry.getMBR();
            for (int dim = 0; dim < rTree.dimension; dim++) {
                nodeMBR.setLow(dim, Math.min(nodeMBR.getLow(dim), entryMBR.getLow(dim)));
                nodeMBR.setHigh(dim, Math.max(nodeMBR.getHigh(dim), entryMBR.getHigh(dim)));
            }
        }
    }


    /**
     * Handles the node split operation when the node exceeds its capacity.
     * This method implements the R*-tree split logic, which may involve creating
     * a new root node or adjusting the parent index node.
     *
     * <p>Key steps:
     * <ol>
     *   <li>Splits the current node into two new nodes</li>
     *   <li>Updates the MBRs of the new nodes</li>
     *   <li>Handles root creation if necessary</li>
     *   <li>Adjusts the parent index node if applicable</li>
     * </ol>
     *
     * @param id The unique identifier for the entry being inserted (must be non-negative)
     * @param mbr The Minimum Bounding Rectangle of the entry (must not be null)
     * @param pathBuffer Stack containing the path from root to current node
     * @param overflowTable Tracks reinsertion attempts per level
     * @param isPathBufferEmpty Indicates if the path buffer is empty (true if no parent exists)
     * @return true if split was successful and tree structure was modified, false otherwise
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
     * Inserts a new entry into the node, handling various cases based on the R-tree variant and node state.
     * This method implements the insertion logic for both standard R-trees and R*-trees, including:
     * <ul>
     *   <li>Direct insertion if space is available</li>
     *   <li>Forced reinsertions for R*-tree variants</li>
     *   <li>Node splitting when capacity is exceeded</li>
     * </ul>
     *
     * @param id The unique identifier for the entry (must be non-negative)
     * @param mbr The Minimum Bounding Rectangle of the entry (must not be null)
     * @param pathBuffer Stack containing the path from root to current node
     * @param overflowTable Tracks reinsertion attempts per level
     * @param documents A set of document IDs associated with this entry (can be null if not applicable)
     * @return true if tree structure was modified (split or reinsertions), false if entry was added without changes
     */
    public boolean insertData(int id, Region mbr, Stack<Integer> pathBuffer, HashMap<Integer, Boolean> overflowTable, HashSet<Integer> documents) {
        // Quick check for containing the MBR and document set
        boolean containsMBR = nodeMBR.contains(mbr);
        boolean containsAllDocs = this.nodeDocuments != null && documents != null && this.nodeDocuments.containsAll(documents);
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
     * Reinsert data into the node based on the R*-tree reinsertion strategy.
     * This method identifies entries to reinsert based on their distances from the node's center,
     * and separates them into two lists: one for reinserted entries and one for entries to keep.
     *
     * <p>The process involves:
     * <ol>
     *   <li>Temporarily adding the new entry to the node</li>
     *   <li>Calculating distances from the node's center for all entries</li>
     *   <li>Sorting entries by distance</li>
     *   <li>Populating reinsert and keep lists based on the calculated distances</li>
     * </ol>
     *
     * @param id The unique identifier for the new entry (must be non-negative)
     * @param mbr The Minimum Bounding Rectangle of the new entry (must not be null)
     * @param reinsert List to hold identifiers of entries to be reinserted
     * @param keep List to hold identifiers of entries to be kept in this node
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


    /**
     * Splits the node into two groups using a hybrid R*-Tree split algorithm.
     * This method implements the R*-tree split logic, which may involve creating
     * a new root node or adjusting the parent index node.
     *
     * <p>Key steps:
     * <ol>
     *   <li>Initializes groups and selects seeds</li>
     *   <li>Assigns entries to groups based on area enlargement</li>
     *   <li>Handles forced assignments to meet minimum load requirements</li>
     *   <li>Returns the two new nodes representing the split</li>
     * </ol>
     *
     * @param id The unique identifier for the entry being inserted (must be non-negative)
     * @param mbr The Minimum Bounding Rectangle of the entry (must not be null)
     * @param group1 List to hold identifiers of entries in the first group
     * @param group2 List to hold identifiers of entries in the second group
     */
    protected void rtreeSplit(int id, Region mbr, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        int totalCapacity = capacity + 1;
        int minimumLoad = (int) Math.floor(capacity * rTree.fillFactor);

        // Initialize mask array to track processed entries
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

                // Assign the entry to the group that enlarges least
                if (bestEnlargement1 < bestEnlargement2) {
                    group1.add(selectedEntryId);
                    Region.combinedRegion(mbr1, nodeEntries.get(selectedEntryId).getMBR());
                } else {
                    group2.add(selectedEntryId);
                    Region.combinedRegion(mbr2, nodeEntries.get(selectedEntryId).getMBR());
                }

                // Mark the selected entry as processed
                processed.replace(selectedEntryId, true);
                remaining--;
            }
        }
    }


    /**
     * Assigns all remaining unprocessed entries to the specified group.
     * This method is used to ensure that all entries are assigned when
     * minimum load requirements are met during node splitting.
     *
     * @param processed A map tracking processed entries (entry ID -> processed status)
     * @param group The group to which remaining entries should be assigned
     */
    protected void assignRemainingToGroup(HashMap<Integer, Boolean> processed, ArrayList<Integer> group) {
        for (Map.Entry<Integer, Boolean> entry : processed.entrySet()) {
            if (!entry.getValue()) {
                group.add(entry.getKey());
                processed.put(entry.getKey(), true);
            }
        }
    }


    /**
      * Splits the node into two groups using a hybrid R*-Tree split algorithm.
      * This method implements the document-aware R*-tree split strategy that considers both
      * spatial proximity and document similarity when dividing entries.
      *
      * <p>The splitting process follows these steps:
      * <ol>
      *   <li>Initializes the split groups and selects seed entries based on maximum area enlargement difference</li>
      *   <li>Iteratively assigns remaining entries to groups by considering:
      *     <ul>
      *       <li>Area enlargement of each group's MBR</li>
      *       <li>Document set similarity using Jaccard distance</li>
      *       <li>R*-tree optimization criteria (overlap and margin)</li>
      *     </ul>
      *   </li>
      *   <li>Enforces minimum fill requirements by forcing assignments when necessary</li>
      *   <li>Updates document sets and MBRs for both resulting groups</li>
      * </ol>
      *
      * @param id The unique identifier of the entry being inserted (must be non-negative)
      * @param mbr The Minimum Bounding Rectangle of the entry to be inserted (must not be null)
      * @param documents The set of document IDs associated with this entry, used for document-aware splits (null for standard R-tree)
      * @param group1 Output parameter that will contain entry IDs assigned to the first group after splitting
      * @param group2 Output parameter that will contain entry IDs assigned to the second group after splitting
      * @throws IllegalStateException if node capacity or minimum fill constraints cannot be satisfied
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
      * Splits the node into two groups using the R*-tree split algorithm.
      * This method implements the R*-tree's topological split strategy which aims to
      * minimize both overlap between nodes and perimeter of resulting MBRs.
      *
      * <p>Key steps of the R*-tree split algorithm:
      * <ol>
      *   <li>Sort entries along each dimension by both lower and upper bounds</li>
      *   <li>Choose split axis that minimizes margin-value sum</li>
      *   <li>Find optimal split index along chosen axis that minimizes overlap</li>
      *   <li>Distribute entries between groups while maintaining minimum fill</li>
      * </ol>
      *
      * @param id The unique identifier for the new entry being inserted
      * @param mbr The Minimum Bounding Rectangle of the new entry
      * @param group1 List to store entry identifiers assigned to the first group
      * @param group2 List to store entry identifiers assigned to the second group
      * @throws IllegalStateException if minimum fill requirements cannot be met
      * @see RstarSplitEntryComparatorLow
      * @see RstarSplitEntryComparatorHigh
      */
    protected void rstarSplit(int id, Region mbr, ArrayList<Integer> group1, ArrayList<Integer> group2) {
        // Create arrays for sorting entries by their MBR coordinates
        final int totalEntries = capacity + 1; // Use actual size instead of capacity + 1

        ArrayList<RstarSplitEntry> dataLow = new ArrayList<>(totalEntries);
        ArrayList<RstarSplitEntry> dataHigh = new ArrayList<>(totalEntries);

        // Add the new entry to the node for split calculation first
        nodeEntries.put(id, new NodeEntry(id, mbr));

        // Calculate distribution parameters based on split policy
        final int nodeSPF = (int)(Math.floor(totalEntries * rTree.splitDistributionFactor));
        final int splitDistribution = totalEntries - (2 * nodeSPF) + 2;

        // Initialize entries for all dimensions
        for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
            int entryId = entry.getKey();
            RstarSplitEntry splitEntry = new RstarSplitEntry(entryId, entry.getValue().getMBR(), 0);
            dataLow.add(splitEntry);
            dataHigh.add(splitEntry);
        }

        // Variables to track the best split axis and ordering
        double minimumMargin = Double.POSITIVE_INFINITY;
        int bestSplitAxis = -1;
        int bestSortOrder = -1;  // 0 for low values, 1 for high values

        // Phase 1: Choose split axis - find the dimension with minimum margin value
        for (int dim = 0; dim < rTree.dimension; dim++) {
            // Set the current dimension for comparison
            for (int i = 0; i < totalEntries; i++) {
                dataLow.get(i).sortDim = dim;
                dataHigh.get(i).sortDim = dim;
            }

            // Sort entries by lower and upper bounds in this dimension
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
      * Picks two seed entries for initializing node split groups based on the R-tree variant.
      * Different variants use distinct criteria for seed selection to optimize split quality:
      *
      * <ul>
      *   <li>Linear variant: Chooses entries with maximum normalized separation along a
      *       single dimension, using O(n) comparisons</li>
      *   <li>R*-tree variant: Selects entries that maximize normalized separation while
      *       considering all dimensions, using O(n) comparisons</li>
      *   <li>Quadratic variant: Picks entries that would waste maximum space if grouped
      *       together, using O(n²) comparisons to evaluate all pairs</li>
      * </ul>
      *
      * @return An int array of length 2 containing the identifiers of the selected seed entries
      * @throws IllegalStateException if node has fewer than 2 entries or no valid seeds found
      * @see #rtreeSplit(int, Region, ArrayList, ArrayList)
      * @see #rstarSplit(int, Region, ArrayList, ArrayList)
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
                    for (NodeEntry entry : nodeEntries.values()) {
                        dimensionLow = Math.min(dimensionLow, entry.getMBR().getLow(dim));
                        dimensionHigh = Math.max(dimensionHigh, entry.getMBR().getHigh(dim));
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

                        if (mbr.getLow(dim) > greatestLowValue) {
                            greatestLowValue = mbr.getLow(dim);
                            entryWithGreatestLow = entryId;
                        }

                        if (mbr.getHigh(dim) < leastHighValue) {
                            leastHighValue = mbr.getHigh(dim);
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

            default:
                throw new IllegalStateException("Unknown RTree variant: " + rTree.treeVariant);
        }

        return new int[]{i1, i2};
    }


    /**
      * Condenses the R*-tree by removing underutilized nodes and reinserting their entries.
      * This operation is a key part of deletion in R*-trees, helping maintain tree efficiency
      * by eliminating nodes that fall below the minimum fill factor.
      *
      * <p>The condensing process:
      * <ol>
      *   <li>Checks if current node's entries are below minimum fill threshold</li>
      *   <li>If under-filled, adds node to reinsert stack and removes it from tree</li>
      *   <li>Updates parent nodes' MBRs to reflect changes</li>
      *   <li>Recursively processes parent nodes until reaching root</li>
      * </ol>
      *
      * @param toReinsert Stack collecting nodes whose entries need reinsertion,
      *                   ordered from lowest to highest tree level
      * @param pathBuffer Stack containing node IDs from root to current node,
      *                   used for upward tree traversal during condensing
      * @throws IllegalStateException if tree becomes invalid during condensing
      */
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

            // Recalculate the MBR of this node
            if (nodeEntries.size() < minimumLoad) {
                // Used space is less than the minimum
                // 1. Eliminate node entry from the parent using node identifier
                parent.deleteEntry(this.identifier);
                // 2. Add this node to the stack to reinsert its entries
                toReinsert.push(this);
            } else {
                // Adjust the entry in parent to contain the new bounding region of this node
                parent.getNodeEntries().get(this.identifier).setMBR(nodeMBR.clone());

                // Recalculate parent's MBR using the optimized method
                parent.nodeMBR = Region.recalculateMBR(parent.getNodeEntriesMBRs());
            }

            // Write parent node back to storage
            rTree.writeNode(parent);

            // Continue condensing up the tree
            parent.condenseTree(toReinsert, pathBuffer);
        }
    }


    /**
     * Loads the state of this node from another node instance.
     * This method is used to copy the contents of a source node into this node,
     * including its entries, MBR, and level.
     *
     * <p>It performs a deep copy of all entries and updates the MBR accordingly.
     * If the R-tree is document-aware, it also clears and populates the document set
     * for this node based on the source node's entries.
     *
     * @param node The source node from which to load data (must not be null)
     * @throws IllegalArgumentException if the source node is null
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
      * Stores the current state of this node in the R-tree and prepares it for persistence.
      * This method handles the following tasks:
      * <ul>
      *   <li>Sets the node type (leaf or index) based on the node's level</li>
      *   <li>For document-aware R-trees:
      *     <ul>
      *       <li>Updates document mappings for index nodes</li>
      *       <li>Maintains parent-child document relationships</li>
      *       <li>Ensures document set consistency across tree levels</li>
      *     </ul>
      *   </li>
      *   <li>Validates node state before storage</li>
      * </ul>
      *
      * <p>This method should be called whenever the node's state has been modified
      * and needs to be persisted to the underlying storage.
      *
      * @return The current node instance after storing its state
      * @throws IllegalStateException if the node's state is invalid for storage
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
                "id=" + identifier +
                ", level=" + level +
                ", type=" + nodeType +
                ", entries=" + nodeEntries.size() +
                ", capacity=" + capacity +
                ", mbr=" + nodeMBR +
                (nodeDocuments != null ? ", documents=" + nodeDocuments.size() : "") +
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
            return Double.compare(o1.region.getLow(o1.sortDim), o2.region.getLow(o2.sortDim));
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
            return Double.compare(o1.region.getHigh(o1.sortDim), o2.region.getHigh(o2.sortDim));
        }
    }
}


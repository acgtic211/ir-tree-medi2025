package org.ual.spatialindex.rtreebase;

import org.ual.spatialindex.spatialindex.NodeEntry;
import org.ual.spatialindex.spatialindex.Region;
import org.ual.spatialindex.spatialindex.SpatialIndex;

import java.util.*;

/**
 * A leaf node in an R-Tree structure that stores actual data entries.
 * <p>
 * BaseLeaf provides leaf-specific implementations for R-Tree operations including:
 * <ul>
 *   <li>Choosing subtrees for insertion</li>
 *   <li>Finding leaf nodes containing specific entries</li>
 *   <li>Splitting nodes when they overflow</li>
 *   <li>Managing data entry deletions</li>
 * </ul>
 * <p>
 * Unlike internal nodes, leaf nodes store actual data entries rather than references
 * to child nodes. The node's capacity is determined by the R-Tree's configured leaf
 * capacity parameter.
 *
 * @see Node
 * @see AbstractRTree
 */
public class Leaf extends Node {
    /**
     * Constructs a new BaseLeaf node with the specified R-Tree and identifier.
     * The node is initialized with a level of 0 (indicating it is a leaf) and
     * the leaf capacity defined in the R-Tree configuration.
     *
     * @param rTree The R-Tree this leaf belongs to.
     * @param identifier The unique identifier for this leaf node.
     */
    public Leaf(AbstractRTree rTree, int identifier) {
        super(rTree, identifier, 0, rTree.leafCapacity);
    }


    /**
     * Chooses the appropriate subtree for insertion at this leaf node. As leaf nodes are terminal nodes
     * in the R-tree structure, this method always returns the current node instance.
     *
     * @param mbr The minimum bounding region of the entry to be inserted
     * @param level The target level for insertion (ignored in leaf nodes since they are always at level 0)
     * @param pathBuffer A stack that tracks the traversal path from root to leaf (modified by parent nodes)
     * @return {@code this} leaf node, as leaf nodes have no subtrees to choose from
     * @see Node#chooseSubtree(Region, int, Stack)
     */
    @Override
    public Node chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer) {
        // Leaf nodes have no children to choose from, so they always return themselves
        return this;
    }


    /**
     * Chooses the subtree to insert into, considering document associations. Since this is a leaf node,
     * it always returns itself as there are no further subtrees to traverse.
     *
     * @param mbr         The minimum bounding region to compare against
     * @param level      The target level for insertion (ignored in leaf nodes)
     * @param pathBuffer A stack that tracks the traversal path (modified by parent nodes)
     * @param doc        A set of document IDs associated with the entry being inserted
     * @return           This leaf node, as leaf nodes have no subtrees to choose from
     * @see #chooseSubtree(Region, int, Stack)
     */
    @Override
    public Node chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer, HashSet<Integer> doc) {
        // Leaf nodes have no children to choose from, similar to the non-document version above
        return this;
    }


    /**
     * Finds the leaf node that contains the given ID and matches the specified region.
     * For performance optimization, this method:
     * <ol>
     *   <li>First checks if the entry ID exists</li>
     *   <li>Only performs region comparison if ID matches</li>
     * </ol>
     *
     * @param mbr The minimum bounding region to match against the entry's region
     * @param id The identifier of the entry to search for
     * @param pathBuffer A stack to store the traversal path (unused in leaf nodes)
     * @return this leaf node if both ID and region match, null otherwise
     * @see Node#findLeaf(int, Region, Stack)
     */
    @Override
    public Leaf findLeaf(int id, Region mbr, Stack<Integer> pathBuffer) {
        // Check if the entry exists in this node
        NodeEntry entry = nodeEntries.get(id);
        if (entry != null && mbr.equals(entry.getMBR())) {
            return this;
        }
        return null;
    }


    /**
     * Splits an overfull leaf node into two new nodes during an insertion operation.
     * This operation is triggered when adding a new entry would exceed the node's capacity.
     * The split algorithm distributes entries between two new nodes to maintain balance
     * and optimal space utilization.
     *
     * <p>The distribution of entries is performed according to the configured R-tree variant:
     * <ul>
     *   <li><b>Linear Split</b> - Chooses split axis and distributions based on extreme coordinates</li>
     *   <li><b>Quadratic Split</b> - Picks seeds that would waste the most area if grouped together</li>
     *   <li><b>R*-tree Split</b> - Minimizes overlap and considers different sort dimensions</li>
     * </ul>
     *
     * @param mbr the minimum bounding region of the new entry
     * @param id the unique identifier for the new entry
     * @return a two-element array containing the newly created leaf nodes where:
     *         <ul>
     *           <li>array[0] - the "left" node containing first partition</li>
     *           <li>array[1] - the "right" node containing second partition</li>
     *         </ul>
     * @see SpatialIndex#RtreeVariantLinear
     * @see SpatialIndex#RtreeVariantQuadratic
     * @see SpatialIndex#RtreeVariantRstar
     */
    @Override
    protected Node[] split(int id, Region mbr) {
        rTree.stats.splits++;

        ArrayList<Integer> g1 = new ArrayList<>(), g2 = new ArrayList<>();

        switch (rTree.treeVariant) {
            case SpatialIndex.RtreeVariantLinear:
            case SpatialIndex.RtreeVariantQuadratic:
                rtreeSplit(id, mbr, g1, g2);
                break;
            case SpatialIndex.RtreeVariantRstar:
                rstarSplit(id, mbr, g1, g2);
                break;
            default:
                throw new IllegalStateException("Unknown RTree variant.");
        }

        // Pre-allocate the result nodes
        Node left = new Leaf(rTree, -1);
        Node right = new Leaf(rTree, -1);

        // Transfer entries to the first node (left)
        for (Integer entryId : g1) {
            NodeEntry entry = nodeEntries.get(entryId);
            if (entry != null) {
                left.insertEntry(entry.getIdentifier(), entry.getMBR());
            }
        }

        // Transfer entries to the second node (right)
        for (Integer entryId : g2) {
            NodeEntry entry = nodeEntries.get(entryId);
            if (entry != null) {
                right.insertEntry(entry.getIdentifier(), entry.getMBR());
            }
        }

        // Return the split nodes
        return new Node[]{left, right};
    }


    /**
     * Splits an overfull leaf node into two nodes when insertion would exceed capacity,
     * considering document associations.
     * <p>
     * The split process uses different strategies based on the RTree variant:
     * <ul>
     *   <li>Linear/Quadratic - Uses {@code rtreeSplit} with document ID optimization</li>
     *   <li>R*-Tree - Uses {@code rstarSplit} focusing on spatial relationships</li>
     * </ul>
     *
     * @param mbr the minimum bounding region of the new entry
     * @param id the identifier of the new entry
     * @param doc the set of document IDs associated with the entry
     * @return a two-element array containing the new nodes:
     *         <ul>
     *           <li>[0] - left node with first partition of entries</li>
     *           <li>[1] - right node with second partition of entries</li>
     *         </ul>
     * @see SpatialIndex#RtreeVariantLinear
     * @see SpatialIndex#RtreeVariantQuadratic
     * @see SpatialIndex#RtreeVariantRstar
     */
    @Override
    protected Node[] split(int id, Region mbr, HashSet<Integer> doc) {
        rTree.stats.splits++;

        ArrayList<Integer> g1 = new ArrayList<>(), g2 = new ArrayList<>();

        switch (rTree.treeVariant) {
            case SpatialIndex.RtreeVariantLinear:
            case SpatialIndex.RtreeVariantQuadratic:
                rtreeSplit(id, mbr, g1, g2, doc);
                break;
            case SpatialIndex.RtreeVariantRstar:
                rstarSplit(id, mbr, g1, g2);
                break;
            default:
                throw new IllegalStateException("Unknown RTree variant.");
        }

        // Create new leaf nodes
        Node left = new Leaf(rTree, -1);
        Node right = new Leaf(rTree, -1);

        // Transfer entries to the first node (left)
        for (Integer entryId : g1) {
            NodeEntry entry = nodeEntries.get(entryId);
            if (entry != null) {
                left.insertEntry(entry.getIdentifier(), entry.getMBR(), entry.getDocument());
            }
        }

        // Transfer entries to the second node (right)
        for (Integer entryId : g2) {
            NodeEntry entry = nodeEntries.get(entryId);
            if (entry != null) {
                right.insertEntry(entry.getIdentifier(), entry.getMBR(), entry.getDocument());
            }
        }

        // Return the split nodes
        return new Node[]{left, right};
    }


    /**
     * Deletes a data entry with the specified ID from this leaf node and rebalances the tree.
     * <p>
     * The deletion process follows these steps:
     * <ol>
     *   <li>Locates and removes the entry matching the given ID</li>
     *   <li>Updates node in storage to reflect removal</li>
     *   <li>Triggers tree condensing to handle underflow</li>
     *   <li>Reinserts entries from eliminated nodes to maintain balance</li>
     * </ol>
     *
     * @param id The identifier of the data entry to delete
     * @param pathBuffer Stack containing the traversal path from root to this leaf node,
     *                   used for upward traversal during the tree condensing phase
     * @throws IllegalStateException if the R-tree is in an invalid state
     * @see #condenseTree(Stack, Stack)
     */
    public void deleteData(int id, Stack<Integer> pathBuffer) {
        // Check if the entry exists in this node
        if (!nodeEntries.containsKey(id)) {
            return;
        }

        // Remove the entry and update the node in storage
        deleteEntry(id);
        rTree.writeNode(this);

        // Collect nodes that need to be reinserted during tree condensing
        Stack<Node> toReinsert = new Stack<>();
        condenseTree(toReinsert, pathBuffer);

        // Re-insert entries from eliminated nodes
        while (!toReinsert.isEmpty()) {
            Node node = toReinsert.pop();
            rTree.deleteNode(node);

            for (Map.Entry<Integer, NodeEntry> entry : node.nodeEntries.entrySet()) {
                // Create overflow table for each insertion
                HashMap<Integer, Boolean> overflowTableMap = new HashMap<>(rTree.stats.treeHeight);
                //boolean[] overflowTable = new boolean[rTree.stats.treeHeight];
                // Java initializes boolean arrays to false by default, so no need for explicit initialization

                NodeEntry nodeEntry = entry.getValue();

                // Reinsert the entry
//                rTree.insertDataImpl(
//                        nodeEntry.getIdentifier(),
//                        nodeEntry.getMBR(),
//                        node.level,
//                        overflowTable
//                );
                rTree.insertDataImpl(
                        nodeEntry.getIdentifier(),
                        nodeEntry.getMBR(),
                        node.level,
                        overflowTableMap
                );
            }
        }
    }


    /**
     * Deletes a data entry with the specified ID and document ID from this leaf node and performs tree rebalancing.
     * This method extends the basic deleteData functionality by considering document associations.
     *
     * @param id The identifier of the data entry to delete
     * @param pathBuffer Stack containing the path from root to this node, used for upward traversal
     *                   during tree condensing
     * @param doc The set of document IDs associated with the entry to be deleted
     */
    public void deleteData(int id, Stack<Integer> pathBuffer, HashSet<Integer> doc) {
        // Find the entry matching the ID and document set
//        NodeEntry entryToDelete = null;
//        for (Map.Entry<Integer, NodeEntry> entry : nodeEntries.entrySet()) {
//            if (entry.getKey() == id &&
//                    entry.getValue().getDocument() != null &&
//                    entry.getValue().getDocument().equals(doc)) {
//                entryToDelete = entry.getValue();
//                break;
//            }
//        }

        if (!nodeEntries.containsKey(id)) {
            return;
        }

        // If ID not found or document set doesn't match, nothing to delete
//        if (entryToDelete == null) {
//            return;
//        }

        // Decrement the total data count for the specific entry being removed.
        if (rTree.stats != null) {
            rTree.stats.decrementData();
        }

        // Remove the entry and update the node in storage
        deleteEntry(id);
        rTree.writeNode(this);

        // Collect nodes that need to be reinserted during tree condensing
        Stack<Node> toReinsert = new Stack<>();
        condenseTree(toReinsert, pathBuffer);

        // Re-insert entries from eliminated nodes
        while (!toReinsert.isEmpty()) {
            Node node = toReinsert.pop();
            rTree.deleteNode(node); // Delete the underflowed node from storage

            for (Map.Entry<Integer, NodeEntry> entry : node.nodeEntries.entrySet()) {
                int entryId = entry.getKey();
                NodeEntry nodeEntry = entry.getValue();

                // Reinsert the entry
                // Check if the node is a leaf and has document sets for this entry
                if (node.isLeaf() && nodeEntry.getDocument() != null) {
                    // Use document-aware insertion for data entries from leaves
                    rTree.insertDataImpl(
                            entryId,
                            nodeEntry.getMBR(),
                            nodeEntry.getDocument()
                    );
                } else {
                    // Fallback to non-document insertion (for leaf entries without docs)
                    // or for reinserting children of internal nodes.
                    HashMap<Integer, Boolean> overflowTableMap = new HashMap<>(rTree.stats.treeHeight);
                    //boolean[] overflowTable = new boolean[rTree.stats.treeHeight];
                    int levelOfEntryToReinsert;

                    if (node.isLeaf()) { // Reinserting data from a leaf node
                        levelOfEntryToReinsert = 0; // Data entries are at level 0
                    } else { // Reinserting a child MBR from an internal node
                        levelOfEntryToReinsert = node.level - 1; // Level of the child node itself
                    }

                    rTree.insertDataImpl(
                            entryId,
                            nodeEntry.getMBR(),
                            levelOfEntryToReinsert,
                            overflowTableMap
                    );
                }
            }
        }
    }
}

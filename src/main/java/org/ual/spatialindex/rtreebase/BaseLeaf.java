package org.ual.spatialindex.rtreebase;

import org.ual.spatialindex.spatialindex.NodeData;
import org.ual.spatialindex.spatialindex.Region;
import org.ual.spatialindex.spatialindex.SpatialIndex;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Stack;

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
  * @see BaseNode
  * @see BaseRTree
  */
public class BaseLeaf extends BaseNode {
    /**
     * Constructs a new BaseLeaf node with the specified R-Tree and identifier.
     * The node is initialized with a level of 0 (indicating it is a leaf) and
     * the leaf capacity defined in the R-Tree configuration.
     *
     * @param rTree The R-Tree this leaf belongs to.
     * @param identifier The unique identifier for this leaf node.
     */
    public BaseLeaf(BaseRTree rTree, int identifier) {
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
      * @see BaseNode#chooseSubtree(Region, int, Stack)
      */
    @Override
    public BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer) {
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
    public BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer, HashSet<Integer> doc) {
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
      * @see BaseNode#findLeaf(Region, int, Stack)
      */
    @Override
    public BaseLeaf findLeaf(Region mbr, int id, Stack<Integer> pathBuffer) {
        // First check if the ID exists at all (faster than region comparison)
        for (int child = 0; child < children; child++) {
            if (dataIdentifiers[child] == id) {
                // Only perform the more expensive region comparison if ID matches
                if (mbr.equals(this.dataMBRs[child])) {
                    return this;
                }
            }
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
       * @param data the entry data that triggered the node overflow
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
    protected BaseNode[] split(NodeData data, Region mbr, int id) {
        rTree.stats.splits++;

        ArrayList<Integer> g1 = new ArrayList<>(), g2 = new ArrayList<>();

        switch (rTree.treeVariant) {
            case SpatialIndex.RtreeVariantLinear:
            case SpatialIndex.RtreeVariantQuadratic:
                rtreeSplit(data, mbr, id, g1, g2);
                break;
            case SpatialIndex.RtreeVariantRstar:
                rstarSplit(data, mbr, id, g1, g2);
                break;
            default:
                throw new IllegalStateException("Unknown RTree variant.");
        }

        // Pre-allocate the result nodes
        BaseNode left = new BaseLeaf(rTree, -1);
        BaseNode right = new BaseLeaf(rTree, -1);

        // Transfer entries to the first node (left)
        for (Integer i : g1) {
            left.insertEntry(entryData.data[i], this.dataMBRs[i], dataIdentifiers[i]);
            // Prevent double-freeing of data
            entryData.data[i] = null;
        }

        // Transfer entries to the second node (right)
        for (Integer i : g2) {
            right.insertEntry(entryData.data[i], this.dataMBRs[i], dataIdentifiers[i]);
            // Prevent double-freeing of data
            entryData.data[i] = null;
        }

        // Return the split nodes
        return new BaseNode[]{left, right};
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
       * @param data the node data that triggered the split operation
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
    protected BaseNode[] split(NodeData data, Region mbr, int id, HashSet<Integer> doc) {
        rTree.stats.splits++;

        ArrayList<Integer> g1 = new ArrayList<>(), g2 = new ArrayList<>();

        switch (rTree.treeVariant) {
            case SpatialIndex.RtreeVariantLinear:
            case SpatialIndex.RtreeVariantQuadratic:
                rtreeSplit(data, mbr, id, g1, g2, doc);
                break;
            case SpatialIndex.RtreeVariantRstar:
                rstarSplit(data, mbr, id, g1, g2);
                break;
            default:
                throw new IllegalStateException("Unknown RTree variant.");
        }

        // Create new leaf nodes
        BaseNode left = new BaseLeaf(rTree, -1);
        BaseNode right = new BaseLeaf(rTree, -1);

        // Transfer entries to the first node (left)
        for (Integer i : g1) {
            left.insertEntry(entryData.data[i], this.dataMBRs[i], dataIdentifiers[i], childDocumentSets[i]);
            // Prevent double-freeing of data
            entryData.data[i] = null;
        }

        // Transfer entries to the second node (right)
        for (Integer i : g2) {
            right.insertEntry(entryData.data[i], this.dataMBRs[i], dataIdentifiers[i], childDocumentSets[i]);
            // Prevent double-freeing of data
            entryData.data[i] = null;
        }

        // Return the split nodes
        return new BaseNode[]{left, right};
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
        // Find the child entry matching the ID
        int childIndex = -1;
        for (int i = 0; i < children; i++) {
            if (dataIdentifiers[i] == id) {
                childIndex = i;
                break;
            }
        }

        // If ID not found, nothing to delete
        if (childIndex == -1) {
            return;
        }

        // Remove the entry and update the node in storage
        deleteEntry(childIndex);
        rTree.writeNode(this);

        // Collect nodes that need to be reinserted during tree condensing
        Stack<BaseNode> toReinsert = new Stack<>();
        condenseTree(toReinsert, pathBuffer);

        // Re-insert entries from eliminated nodes
        while (!toReinsert.isEmpty()) {
            BaseNode node = toReinsert.pop();
            rTree.deleteNode(node);

            for (int i = 0; i < node.children; i++) {
                // Create overflow table for each insertion
                boolean[] overflowTable = new boolean[rTree.stats.treeHeight];
                // Java initializes boolean arrays to false by default, so no need for explicit initialization

                // Reinsert the entry
                rTree.insertDataImpl(
                    node.entryData.data[i],
                    node.dataMBRs[i],
                    node.dataIdentifiers[i],
                    node.level,
                    overflowTable
                );

                // Prevent memory leak by clearing reference
                if (node.entryData != null && node.entryData.data != null) { // Check if nodeData and its internal array exist
                    node.entryData.data[i] = null;
                }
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
        // Find the child entry matching the ID and document set
        int childIndex = -1;
        for (int i = 0; i < children; i++) {
            if (dataIdentifiers[i] == id && childDocumentSets[i] != null && childDocumentSets[i].equals(doc)) {
                childIndex = i;
                break;
            }
        }

        // If ID not found or document set doesn't match, nothing to delete
        if (childIndex == -1) {
            return;
        }

        // Decrement the total data count for the specific entry being removed.
        if (rTree.stats != null) {
            rTree.stats.decrementData();
        }

        // Remove the entry and update the node in storage
        // deleteEntry also nulls nodeData.data[childIndex] if nodeData is not null
        deleteEntry(childIndex);
        rTree.writeNode(this);

        // Collect nodes that need to be reinserted during tree condensing
        Stack<BaseNode> toReinsert = new Stack<>();
        condenseTree(toReinsert, pathBuffer);

        // Re-insert entries from eliminated nodes
        while (!toReinsert.isEmpty()) {
            BaseNode node = toReinsert.pop();
            rTree.deleteNode(node); // Delete the underflowed node from storage

            for (int i = 0; i < node.children; i++) {
                // Reinsert the entry
                // Check if the node is a leaf and has document sets for this entry
                if (node.isLeaf() && node.getChildDocumentSets() != null && node.getChildDocumentSet(i) != null) {
                    // Use document-aware insertion for data entries from leaves
                    rTree.insertDataImpl(
                            node.entryData.data[i], // Safe: node is a leaf, so nodeData is not null
                            node.dataMBRs[i],
                            node.dataIdentifiers[i],
                            node.getChildDocumentSet(i)
                    );
                } else {
                    // Fallback to non-document insertion (for leaf entries without docs)
                    // or for reinserting children of internal nodes.
                    boolean[] overflowTable = new boolean[rTree.stats.treeHeight];
                    NodeData dataToReinsert;
                    int levelOfEntryToReinsert;

                    if (node.isLeaf()) { // Reinserting data from a leaf node
                        dataToReinsert = node.entryData.data[i]; // nodeData is valid
                        levelOfEntryToReinsert = 0; // Data entries are at level 0
                    } else { // Reinserting a child MBR from an internal node
                        dataToReinsert = null; // Child MBRs don't have separate NodeData in parent
                        levelOfEntryToReinsert = node.level - 1; // Level of the child node itself
                    }

                    rTree.insertDataImpl(
                            dataToReinsert,
                            node.dataMBRs[i],
                            node.dataIdentifiers[i],
                            levelOfEntryToReinsert,
                            overflowTable
                    );
                }

                // Clear references to prevent potential memory leaks during tree rebalancing.
                // NodeData objects may persist until rTree.deleteNode(node) completes,
                // so explicitly null data references as entries are reinserted elsewhere.
                if (node.isLeaf() && node.entryData != null && node.entryData.data != null) {
                    node.entryData.data[i] = null;
                }
            }
        }
    }
}

package org.ual.spatialindex.rtreebase;

import org.ual.spatialindex.spatialindex.NodeData;
import org.ual.spatialindex.spatialindex.Region;
import org.ual.spatialindex.spatialindex.SpatialIndex;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Stack;

public class BaseLeaf extends BaseNode {
    public BaseLeaf(BaseRTree rTree, int identifier) {
        super(rTree, identifier, 0, rTree.leafCapacity);
    }

    /**
     * Chooses the subtree to insert into. Since this is a leaf node, it always returns itself.
     *
     * @param mbr The minimum bounding region to compare against.
     * @param level The level of the tree (not used here).
     * @param pathBuffer A stack to store the path to the found leaf (not used here).
     * @return This leaf node, as it has no children to choose from.
     */
    @Override
    public BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer) {
        // Leaf nodes have no children to choose from, so they always return themselves
        return this;
    }

    /**
     * Chooses the subtree to insert into. Since this is a leaf node, it always returns itself.
     *
     * @param mbr The minimum bounding region to compare against.
     * @param level The level of the tree (not used here).
     * @param pathBuffer A stack to store the path to the found leaf (not used here).
     * @param doc A set of document IDs associated with the entry being inserted (not used here).
     * @return This leaf node, as it has no children to choose from.
     */
    @Override
    public BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer, HashSet<Integer> doc) {
        // Leaf nodes have no children to choose from, similar to the non-document version above
        return this;
    }

    /**
     * Finds the leaf node that contains the given ID and matches the specified region.
     * This method is optimized for performance by first checking if the ID exists before
     * performing a more expensive region comparison.
     *
     * @param mbr The region to compare against.
     * @param id The ID to search for.
     * @param pathBuffer A stack to store the path to the found leaf (not used here).
     * @return The current node if the ID and region match, null otherwise.
     */
    @Override
    public BaseLeaf findLeaf(Region mbr, int id, Stack<Integer> pathBuffer) {
        // First check if the ID exists at all (faster than region comparison)
        for (int child = 0; child < children; child++) {
            if (identifiers[child] == id) {
                // Only perform the more expensive region comparison if ID matches
                if (mbr.equals(this.mbr[child])) {
                    return this;
                }
            }
        }
        return null;
    }


    /**
      * Splits an overfull leaf node into two new nodes when insertion would exceed capacity.
      * The split process distributes the entries between two new nodes based on the configured
      * RTree variant's split strategy (Linear, Quadratic, or R*-Tree).
      *
      * @param data The node data to be inserted that caused the split
      * @param mbr The minimum bounding region of the data being inserted
      * @param id The identifier of the entry being inserted
      * @return An array of length 2 containing the two newly created nodes:
      *         index 0 contains the left node, index 1 contains the right node.
      *         Both nodes will be leaf nodes of the same level as the original.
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
            left.insertEntry(nodeData.data[i], this.mbr[i], identifiers[i]);
            // Prevent double-freeing of data
            nodeData.data[i] = null;
        }

        // Transfer entries to the second node (right)
        for (Integer i : g2) {
            right.insertEntry(nodeData.data[i], this.mbr[i], identifiers[i]);
            // Prevent double-freeing of data
            nodeData.data[i] = null;
        }

        // Return the split nodes
        return new BaseNode[]{left, right};
    }


    /**
      * Splits an overfull leaf node into two new nodes when insertion would exceed capacity.
      * The split process distributes the entries between two new nodes based on the configured
      * RTree variant's split strategy. For Linear and Quadratic variants, it uses rtreeSplit
      * which considers document IDs, while for R*-Tree variant it uses rstarSplit.
      *
      * @param data The node data to be inserted that triggered the split operation
      * @param mbr The minimum bounding region of the new data entry
      * @param id The identifier of the new entry to be inserted
      * @param doc A set of document IDs associated with the entry being inserted
      * @return An array containing two newly created leaf nodes:
      *         [0] = left node containing the first partition of entries
      *         [1] = right node containing the second partition of entries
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
            left.insertEntry(nodeData.data[i], this.mbr[i], identifiers[i], childDocumentSets[i]);
            // Prevent double-freeing of data
            nodeData.data[i] = null;
        }

        // Transfer entries to the second node (right)
        for (Integer i : g2) {
            right.insertEntry(nodeData.data[i], this.mbr[i], identifiers[i], childDocumentSets[i]);
            // Prevent double-freeing of data
            nodeData.data[i] = null;
        }

        // Return the split nodes
        return new BaseNode[]{left, right};
    }


    /**
      * Deletes a data entry with the specified ID from this leaf node and performs tree rebalancing.
      * This method first locates the entry by ID, removes it from the node, and then triggers the
      * tree condensing process. During condensing, underflowed nodes are identified and their entries
      * are collected for reinsertion to maintain tree balance.
      *
      * @param id The identifier of the data entry to delete
      * @param pathBuffer Stack containing the path from root to this node, used for upward traversal
      *                   during tree condensing
      */
    public void deleteData(int id, Stack<Integer> pathBuffer) {
        // Find the child entry matching the ID
        int childIndex = -1;
        for (int i = 0; i < children; i++) {
            if (identifiers[i] == id) {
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
                    node.nodeData.data[i],
                    node.mbr[i],
                    node.identifiers[i],
                    node.level,
                    overflowTable
                );

                // Prevent memory leak by clearing reference
                node.nodeData.data[i] = null;
            }
        }

        // TODO ORIGINAL CODE
//        int child;
//        for (child = 0; child < children; child++) {
//            if (identifiers[child] == id)
//                break;
//        }
//
//        deleteEntry(child);
//        rTree.writeNode(this);
//
//        Stack<BaseNode> toReinsert = new Stack<>();
//        condenseTree(toReinsert, pathBuffer);
//
//        // re-insert eliminated nodes.
//        while (! toReinsert.empty()) {
//            BaseNode n = toReinsert.pop();
//            rTree.deleteNode(n);
//
//            for (child = 0; child < n.children; child++) {
//                // keep this in the for loop. The tree height might change after insertions.
//                boolean[] overflowTable = new boolean[rTree.stats.treeHeight];
//                for (int level = 0; level < rTree.stats.treeHeight; level++) overflowTable[level] = false;
//
//                rTree.insertDataImpl(n.nodeData.data[child],
//                        n.mbr[child], n.identifiers[child],
//                        n.level, overflowTable);
//                n.nodeData.data[child] = null;
//            }
//        }

    }

    // TODO NON TESTED METHOD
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
//        int childIndex = -1;
//        for (int i = 0; i < children; i++) {
//            if (identifiers[i] == id && docList[i] != null && docList[i].equals(doc)) {
//                childIndex = i;
//                break;
//            }
//        }
//
//        // If ID not found or document set doesn't match, nothing to delete
//        if (childIndex == -1) {
//            return;
//        }
//
//        // Remove the entry and update the node in storage
//        deleteEntry(childIndex);
//        rTree.writeNode(this);
//
//        // Collect nodes that need to be reinserted during tree condensing
//        Stack<BaseNode> toReinsert = new Stack<>();
//        condenseTree(toReinsert, pathBuffer);
//
//        // Re-insert entries from eliminated nodes
//        while (!toReinsert.isEmpty()) {
//            BaseNode node = toReinsert.pop();
//            rTree.deleteNode(node);
//
//            for (int i = 0; i < node.children; i++) {
//                // Create overflow table for each insertion
//                boolean[] overflowTable = new boolean[rTree.stats.treeHeight];
//
//                // Reinsert the entry with document information
//                if (node.docList != null && node.docList[i] != null) {
//                    // Use document-aware insertion
//                    rTree.insertDataImpl(
//                            node.nodeData.data[i],
//                            node.mbr[i],
//                            node.identifiers[i],
//                            node.level,
//                            node.docList[i]
//                    );
//                } else {
//                    // Fallback to non-document insertion if no document info is available
//                    rTree.insertDataImpl(
//                        node.nodeData.data[i],
//                        node.mbr[i],
//                        node.identifiers[i],
//                        node.level,
//                        overflowTable
//                    );
//                }
//
//                // Prevent memory leak by clearing reference
//                node.nodeData.data[i] = null;
//            }
//        }
    }
}

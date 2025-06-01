package org.ual.spatialindex.rtreebase;

import org.ual.spatialindex.spatialindex.NodeData;
import org.ual.spatialindex.spatialindex.Region;
import org.ual.spatialindex.spatialindex.SpatialIndex;

import java.util.*;

public class BaseIndex extends BaseNode {
    public BaseIndex(BaseRTree rTree, int identifier, int level) {
        super(rTree, identifier, level, rTree.indexCapacity);
    }


    /**
      * Chooses the optimal subtree node for inserting a given region at a specified level.
      * The selection algorithm varies based on the R-tree variant:
      * - For R*-tree at level 1 (parent of leaves): Uses overlap minimization
      * - For all other cases: Uses area enlargement minimization
      *
      * The method traverses the tree recursively, recording the path in the buffer.
      *
      * @param mbr The region to be inserted
      * @param level The target level where the region should be inserted (0 for leaf)
      * @param pathBuffer Stack to record the traversal path from root to target node
      * @return The selected node at the target level where the region should be inserted
      */
    public BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer) {
        // Early return if we've reached the target level
        if (this.level == level) {
            return this;
        }

        // Record path for tracking traversal
        pathBuffer.push(identifier);

        // Select appropriate child based on tree variant
        int child;
        if (rTree.treeVariant == SpatialIndex.RtreeVariantRstar && this.level == 1) {
            // For R*-tree when pointing to leaves, use overlap minimization
            child = findLeastOverlap(mbr);
        } else {
            // For all other cases, use area enlargement minimization
            child = findLeastEnlargement(mbr);
        }

        // Continue traversal with selected child
        BaseNode nextNode = rTree.readNode(identifiers[child]);
        return nextNode.chooseSubtree(mbr, level, pathBuffer);
    }


    /**
     * Chooses the optimal subtree node for inserting a region with document associations.
     * This method optimizes the selection process based on the R-tree variant:
     * - For R*-tree at level 1: Uses spatial overlap minimization
     * - For other cases: Uses a hybrid approach combining spatial and document criteria
     *
     * @param mbr The region to be inserted
     * @param level The target level for insertion (0 = leaf)
     * @param pathBuffer Stack recording the traversal path
     * @param documents Document IDs associated with the entry
     * @return The optimal node at the target level for insertion
     */
    public BaseNode chooseSubtree(Region mbr, int level, Stack<Integer> pathBuffer, HashSet<Integer> documents) {
        // Early return if we've reached the target level
        if (this.level == level) {
            return this;
        }

        // Record path for tracking traversal
        pathBuffer.push(identifier);

        // Select appropriate child based on tree variant and level
        int child;
        if (rTree.treeVariant == SpatialIndex.RtreeVariantRstar && this.level == 1) {
            // For R*-tree when pointing to leaves, use pure spatial criteria
            child = findLeastOverlap(mbr);
        } else {
            // For all other cases, use hybrid spatial-document criteria
            child = findLeastEnlargement(mbr, documents);
        }

        // Continue traversal with selected child
        BaseNode nextNode = rTree.readNode(identifiers[child]);
        return nextNode.chooseSubtree(mbr, level, pathBuffer, documents);
    }



    /*
    1. Incorporate Document Awareness in Splitting
        If your tree is document-aware, ensure that the splitting logic considers document similarity or overlap
        in addition to spatial metrics. For example:

        Group entries with similar document sets into the same node.
        Use a scoring function that combines spatial overlap and document similarity.
     */
//    protected void split(BaseNode left, BaseNode right) {
//        // Sort entries by spatial and document similarity
//        entries.sort((e1, e2) -> {
//            double spatialScore = e1.getMBR().getOverlap(e2.getMBR());
//            double documentScore = calculateDocumentSimilarity(e1.getDocuments(), e2.getDocuments());
//            return Double.compare(spatialScore + documentScore, 0);
//        });
//
//        // Distribute entries between left and right nodes
//        for (Entry entry : entries) {
//            if (left.canAccommodate(entry)) {
//                left.addEntry(entry);
//            } else {
//                right.addEntry(entry);
//            }
//        }
//    }


    /**
      * Splits the current node into two new nodes based on the specified region and identifier.
      * The split is performed according to the R-tree variant being used:
      * - Linear split: Simple and fast, splits along one dimension
      * - Quadratic split: More sophisticated, minimizes area enlargement
      * - R* split: Most complex, optimizes overlap and perimeter
      *
      * The resulting nodes maintain the following invariants:
      * - Each node has at least the minimum required entries
      * - The combined entries equal the original node's entries plus the new entry
      *
      * @param data The node data payload to be incorporated in the split
      * @param mbr  The minimum bounding region of the new entry
      * @param id   The unique identifier for the new entry
      * @return An array of two nodes: [0] = left node (keeps original id), [1] = right node (new id)
      */
    protected BaseNode[] split(NodeData data, Region mbr, int id) {
        rTree.stats.splits++;

        // Initialize groups for split distribution
        ArrayList<Integer> g1 = new ArrayList<>(capacity / 2);
        ArrayList<Integer> g2 = new ArrayList<>(capacity / 2);

        // Determine split strategy based on tree variant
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

        // Create new nodes for the split
        BaseNode left = new BaseIndex(rTree, identifier, level);
        BaseNode right = new BaseIndex(rTree, -1, level);

        // Populate left node with entries from first group
        for (int i : g1) {
            left.insertEntry(null, this.mbr[i], identifiers[i]);
        }

        // Populate right node with entries from second group
        for (int i : g2) {
            right.insertEntry(null, this.mbr[i], identifiers[i]);
        }

        // Return the two nodes resulting from the split
        return new BaseNode[]{left, right};


        //TODO ORIGINAL
//        rTree.stats.splits++;
//
//        ArrayList<Integer> g1 = new ArrayList<>(), g2 = new ArrayList<>();
//
//        switch (rTree.treeVariant) {
//            case SpatialIndex.RtreeVariantLinear:
//            case SpatialIndex.RtreeVariantQuadratic:
//                rtreeSplit(data, mbr, id, g1, g2);
//                break;
//            case SpatialIndex.RtreeVariantRstar:
//                rstarSplit(data, mbr, id, g1, g2);
//                break;
//            default:
//                throw new IllegalStateException("Unknown RTree variant.");
//        }
//
//        BaseNode left = new BaseIndex(rTree, identifier, level);
//        BaseNode right = new BaseIndex(rTree, -1, level);
//
//        int index;
//
//        for (index = 0; index < g1.size(); index++) {
//            int i = g1.get(index);
//            left.insertEntry(null, this.mbr[i], identifiers[i]);
//        }
//
//        for (index = 0; index < g2.size(); index++) {
//            int i = g2.get(index);
//            right.insertEntry(null, this.mbr[i], identifiers[i]);
//        }
//
//        BaseNode[] ret = new BaseNode[2];
//        ret[0] = left;
//        ret[1] = right;
//
//        return ret;
    }


    /**
      * Splits the current node into two new nodes when a document set is associated with the entry.
      * This specialized version of split handles document-aware spatial entries by implementing the
      * R-tree split algorithm with document associations preserved. The method:
      *
      * 1. Determines the optimal split strategy based on tree variant:
      *    - Linear split: Fast but basic distribution
      *    - Quadratic split: Balanced spatial distribution
      *    - R*-tree split: Optimized for overlap minimization
      * 2. Creates two new nodes (left and right) with appropriate capacity
      * 3. Distributes entries between nodes while:
      *    - Maintaining minimum fill requirements
      *    - Preserving document references
      *    - Optimizing spatial overlap
      *    - Updating document set collections
      *
      * @param data      The node data payload containing entry information (may be null)
      * @param mbr       The minimum bounding region of the new entry to be inserted
      * @param id        The unique identifier for the new entry
      * @param documents The set of document IDs associated with the entry
      * @return         An array containing two BaseNode objects: [0]=left node (keeps original id),
      *                 [1]=right node (new id)
      */
    protected BaseNode[] split(NodeData data, Region mbr, int id, HashSet<Integer> documents) {
        rTree.stats.splits++;

        // Initialize distribution groups with adequate capacity
        ArrayList<Integer> g1 = new ArrayList<>(capacity / 2 + 1);
        ArrayList<Integer> g2 = new ArrayList<>(capacity / 2 + 1);

        // Choose split algorithm based on tree variant
        switch (rTree.treeVariant) {
            case SpatialIndex.RtreeVariantLinear:
            case SpatialIndex.RtreeVariantQuadratic:
                rtreeSplit(data, mbr, id, g1, g2, documents);
                break;
            case SpatialIndex.RtreeVariantRstar:
                rstarSplit(data, mbr, id, g1, g2);//TODO THIS DOES NOT TAKE INTO ACCOUNT DOCS
                break;
            default:
                throw new IllegalStateException("Unknown RTree variant: " + rTree.treeVariant);
        }

        // Create new nodes for the split result
        BaseNode left = new BaseIndex(rTree, identifier, level);
        BaseNode right = new BaseIndex(rTree, -1, level);

        // Distribute entries to left node
        for (int i : g1) {
            left.insertEntry(null, this.mbr[i], identifiers[i], childDocumentSets[i]);
        }

        // Distribute entries to right node
        for (int i : g2) {
            right.insertEntry(null, this.mbr[i], identifiers[i], childDocumentSets[i]);
        }

        // Return the two new nodes
        return new BaseNode[]{left, right};
    }



    /**
      * Finds the child node requiring the least enlargement to accommodate a new region.
      * This method implements a key optimization heuristic of the R-tree insertion algorithm
      * by selecting the subtree that requires minimal expansion to include the new region.
      *
      * The selection process:
      * 1. Calculates area enlargement needed for each child node
      * 2. In case of ties (same enlargement), uses the child with smaller current area
      * 3. Returns immediately if a perfect fit is found (no enlargement needed)
      *
      * @param r The region to be inserted into the tree
      * @return The index of the child node that requires the least enlargement to include the region
      */
    protected int findLeastEnlargement(Region r) {
        double minEnlargement = Double.POSITIVE_INFINITY;
        double minArea = Double.POSITIVE_INFINITY;
        int best = 0; // Initialize to first child instead of -1

        for (int child = 0; child < children; child++) {
            Region combined = mbr[child].combinedRegion(r);
            double currentArea = mbr[child].getArea();
            double enlargement = combined.getArea() - currentArea;

            // Select entry with least enlargement, or with smallest area as tie-breaker
            if (enlargement < minEnlargement ||
                (enlargement == minEnlargement && currentArea < minArea)) {
                minEnlargement = enlargement;
                minArea = currentArea;
                best = child;
            }
        }

        return best;


        //TODO ORIGINAL
//        double area = Double.POSITIVE_INFINITY;
//        int best = -1;
//
//        for (int child = 0; child < children; child++) {
//            Region t = mbr[child].combinedRegion(r);
//
//            double a = mbr[child].getArea();
//            double enl = t.getArea() - a;
//
//            if (enl < area) {
//                area = enl;
//                best = child;
//            } else if (enl == area) {
//                if (a < mbr[best].getArea())
//                    best = child;
//            }
//        }
//
//        return best;
    }

    /**
      * Finds the optimal child node for insertion by balancing spatial enlargement and document similarity.
      * Uses a hybrid scoring approach that combines:
      * 1. Spatial criteria: Area enlargement required to include the new region
      * 2. Document criteria: Jaccard distance between document sets
      *
      * The final selection is weighted using the tree's betaArea parameter:
      * score = (betaArea * enlargement) + ((1 - betaArea) * documentDistance)
      *
      * @param r   The region to be inserted into the tree
      * @param documents The set of document IDs associated with the region (may be null)
      * @return    The index of the child requiring minimal combined enlargement and document distance
      */
    protected int findLeastEnlargement(Region r, HashSet<Integer> documents) {
        double minScore = Double.POSITIVE_INFINITY;
        double minEnlargement = Double.POSITIVE_INFINITY;
        double minArea = Double.POSITIVE_INFINITY;
        int best = 0; // Initialize to first child to avoid -1 case

        for (int child = 0; child < children; child++) {
            // Calculate spatial enlargement
            Region combined = mbr[child].combinedRegion(r);
            double enlargement = combined.getArea() - mbr[child].getArea();
            double currentArea = mbr[child].getArea();

            // Calculate combined score based on spatial and document criteria
            double docSimilarity = (documents == null || childDocumentSets[child] == null) ? 1.0 :
                                   docDistance(documents, childDocumentSets[child]);
            double score = rTree.getBetaArea() * enlargement +
                          (1 - rTree.getBetaArea()) * docSimilarity;

            // Select entry with best score, using enlargement and area as tie-breakers
            if (score < minScore ||
                (score == minScore && enlargement < minEnlargement) ||
                (score == minScore && enlargement == minEnlargement && currentArea < minArea)) {
                minScore = score;
                minEnlargement = enlargement;
                minArea = currentArea;
                best = child;
            }
        }

        return best;
    }


    /**
      * Finds the leaf node containing the specified region with the given ID.
      * Traverses the tree recursively from this index node downward, recording the path taken.
      * Only examines child nodes whose MBRs fully contain the target region.
      *
      * @param mbr The target region to search for in the tree
      * @param id The identifier of the entry to locate
      * @param pathBuffer A stack that records node identifiers along the traversal path (from root to leaf).
      *                  The path can be used later for tree adjustments after modifications.
      * @return The leaf node containing the region with matching ID, or null if no such leaf exists
      * @see BaseLeaf
      */
    public BaseLeaf findLeaf(Region mbr, int id, Stack<Integer> pathBuffer) {
        // Record current node in traversal path
        pathBuffer.push(identifier);

        // Examine each child that could contain the target region
        for (int child = 0; child < children; child++) {
            if (this.mbr[child].contains(mbr)) {
                // Read the child node and continue search recursively
                BaseNode childNode = rTree.readNode(identifiers[child]);
                BaseLeaf leaf = childNode.findLeaf(mbr, id, pathBuffer);

                // Return immediately if found to avoid unnecessary traversals
                if (leaf != null) {
                    return leaf;
                }
            }
        }

        // Remove this node from path when backtracking
        pathBuffer.pop();
        return null;
    }


    // TODO RESTORED ORIGINAL
    // TODO THIS WAS THE BROKEN ONE!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!

    // TODO ORIGINAL
//    protected int findLeastOverlap(Region r) {
//        OverlapEntry[] entries = new OverlapEntry[children];
//
//        double leastOverlap = Double.POSITIVE_INFINITY;
//        double me = Double.POSITIVE_INFINITY;
//        int best = -1;
//
//        // find combined region and enlargement of every entry and store it.
//        for (int child = 0; child < children; child++) {
//            OverlapEntry e = new OverlapEntry();
//
//            e.id = child;
//            e.original = mbr[child];
//            e.combined = mbr[child].combinedRegion(r);
//            e.originalArea = e.original.getArea();
//            e.combinedArea = e.combined.getArea();
//            e.enlargement = e.combinedArea - e.originalArea;
//            entries[child] = e;
//
//            if (e.enlargement < me) {
//                me = e.enlargement;
//                best = child;
//            } else if (e.enlargement == me && e.originalArea < entries[best].originalArea) {
//                best = child;
//            }
//        }
//
//        if (me < SpatialIndex.EPSILON || me > SpatialIndex.EPSILON) {
//            int iterations;
//
//            if (children > rTree.nearMinimumOverlapFactor) {
//                // sort entries in increasing order of enlargement.
//                Arrays.sort(entries, new OverlapEntryComparator());
//                iterations = rTree.nearMinimumOverlapFactor;
//            } else {
//                iterations = children;
//            }
//
//            // calculate overlap of most important original entries (near
//            // minimum overlap cost).
//            for (int index = 0; index < iterations; index++) {
//                double dif = 0.0;
//                OverlapEntry e = entries[index];
//
//                for (int child = 0; child < children; child++) {
//                    if (e.id != child) {
//                        double f = e.combined.getIntersectingArea(mbr[child]);
//                        if (f != 0.0)
//                            dif += f - e.original.getIntersectingArea(mbr[child]);
//                    }
//                } // for (cChild)
//
//                if (dif < leastOverlap) {
//                    leastOverlap = dif;
//                    best = index;
//                } else if (dif == leastOverlap) {
//                    if (e.enlargement == entries[best].enlargement) {
//                        // keep the one with least area.
//                        if (e.original.getArea() < entries[best].original.getArea())
//                            best = index;
//                    } else {
//                        // keep the one with least enlargement.
//                        if (e.enlargement < entries[best].enlargement)
//                            best = index;
//                    }
//                }
//            } // for (cIndex)
//        }
//
//        return entries[best].id;
//    }


    /**
       * Finds the child node that minimizes overlap when inserting a new region.
       * Implements the R*-tree optimization strategy for minimizing overlap between nodes
       * at the same level, which is critical for query performance.
       *
       * The selection process follows these steps:
       * 1. Pre-selection phase: O(n)
       *    - Calculates enlargement and combined regions for all child entries
       *    - Identifies the entry requiring minimum enlargement as fast path
       * 2. Sorting phase: O(n log k) where k = nearMinimumOverlapFactor
       *    - Orders entries by enlargement to identify most promising candidates
       * 3. Detailed evaluation phase: O(k * n) where k = nearMinimumOverlapFactor
       *    - Calculates actual overlap increase for top k candidates
       *    - Uses area as tie-breaker when overlap differences are equal
       *
       * @param r The region to be inserted into the tree
       * @return The index of the child node that minimizes overlap with neighboring entries
       * @see SpatialIndex#RtreeVariantRstar
       */
    protected int findLeastOverlap(Region r) {
//        OverlapEntry[] entries = new OverlapEntry[children];
//
//        double minEnlargement = Double.POSITIVE_INFINITY;
//        int bestByEnlargement = 0;
//
//        // First pass: Calculate combined region and enlargement for each entry
//        // Also track the entry with minimum enlargement as a fast path
//        for (int child = 0; child < children; child++) {
//            OverlapEntry e = new OverlapEntry();
//            e.id = child;
//            e.original = mbr[child];
//            e.combined = mbr[child].combinedRegion(r);
//            e.originalArea = e.original.getArea();
//            e.combinedArea = e.combined.getArea();
//            e.enlargement = e.combinedArea - e.originalArea;
//            entries[child] = e;
//
//            // Track minimum enlargement entry (with area as tie-breaker)
//            if (e.enlargement < minEnlargement ||
//                (e.enlargement == minEnlargement && e.originalArea < entries[bestByEnlargement].originalArea)) {
//                minEnlargement = e.enlargement;
//                bestByEnlargement = child;
//            }
//        }
//
//        // Fast path: If enlargement is zero or close to zero, return immediately
//        if (Math.abs(minEnlargement) <= SpatialIndex.EPSILON) {
//            return bestByEnlargement;
//        }
//
//        // Second pass: Process only most promising entries for detailed overlap calculation
//        double leastOverlap = Double.POSITIVE_INFINITY;
//        int bestByOverlap = bestByEnlargement;
//        int iterations;
//
//        // Determine how many entries to evaluate for detailed overlap calculation
//        if (children > rTree.nearMinimumOverlapFactor) {
//            Arrays.sort(entries, new OverlapEntryComparator());
//            iterations = rTree.nearMinimumOverlapFactor;
//        } else {
//            iterations = children;
//        }
//
//        // Calculate overlap difference for the most promising entries
//        for (int index = 0; index < iterations; index++) {
//            double overlapDiff = 0.0;
//            OverlapEntry e = entries[index];
//
//            // Calculate how much this entry's overlap with others would increase
//            for (int child = 0; child < children; child++) {
//                if (e.id != child) {
//                    double newOverlap = e.combined.getIntersectingArea(mbr[child]);
//                    if (newOverlap > 0.0) {
//                        overlapDiff += newOverlap - e.original.getIntersectingArea(mbr[child]);
//                    }
//                }
//            }
//
//            // Update best entry if this one has less overlap increase
//            if (overlapDiff < leastOverlap) {
//                leastOverlap = overlapDiff;
//                bestByOverlap = index;
//            } else if (overlapDiff == leastOverlap) {
//                // Break ties using enlargement and area in that order
//                OverlapEntry best = entries[bestByOverlap];
//                if (e.enlargement < best.enlargement ||
//                    (e.enlargement == best.enlargement && e.originalArea < best.originalArea)) {
//                    bestByOverlap = index;
//                }
//            }
//        }
//
//        return entries[bestByOverlap].id;


        // TODO IMPROVEMENT

        OverlapEntry[] entries = new OverlapEntry[children];

        // Pre-selection phase: Find entry with minimum enlargement in linear time
        double minEnlargement = Double.POSITIVE_INFINITY;
        int bestByEnlargement = 0;
        boolean isFirstEntry = true;

        // First pass: Calculate combined region and enlargement for each entry
        for (int child = 0; child < children; child++) {
            OverlapEntry e = new OverlapEntry();
            e.id = child;
            e.original = mbr[child];
            e.combined = mbr[child].combinedRegion(r);
            e.originalArea = e.original.getArea();
            e.combinedArea = e.combined.getArea();
            e.enlargement = e.combinedArea - e.originalArea;
            entries[child] = e;

            // Handle the first entry specially to avoid uninitialized variable issues
            if (isFirstEntry) {
                minEnlargement = e.enlargement;
                bestByEnlargement = child;
                isFirstEntry = false;
            }
            // Update minimum enlargement entry (with area as tie-breaker)
            else if (e.enlargement < minEnlargement ||
                (e.enlargement == minEnlargement && e.originalArea < entries[bestByEnlargement].originalArea)) {
                minEnlargement = e.enlargement;
                bestByEnlargement = child;
            }
        }

        // Fast path: If enlargement is zero (perfect fit), return immediately
        if (Math.abs(minEnlargement) <= SpatialIndex.EPSILON) {
            return bestByEnlargement;
        }

        // Detailed evaluation phase: Calculate overlap for most promising entries
        double leastOverlap = Double.POSITIVE_INFINITY;
        int bestByOverlap = 0;
        int iterations;

        // Determine how many entries to evaluate in detail
        if (children > rTree.nearMinimumOverlapFactor) {
            // Sort only when we have more entries than our evaluation limit
            Arrays.sort(entries, new OverlapEntryComparator());
            iterations = rTree.nearMinimumOverlapFactor;
        } else {
            iterations = children;
        }

        // Calculate overlap difference for the most promising entries
        for (int index = 0; index < iterations; index++) {
            OverlapEntry e = entries[index];
            double overlapDiff = 0.0;

            // Calculate how much this entry's overlap with others would increase
            for (int i = 0; i < children; i++) {
                if (e.id != i) {
                    double newOverlap = e.combined.getIntersectingArea(mbr[i]);
                    if (newOverlap > 0.0) {
                        overlapDiff += newOverlap - e.original.getIntersectingArea(mbr[i]);
                    }
                }
            }

            // Use first entry as initial best value
            if (index == 0) {
                leastOverlap = overlapDiff;
                bestByOverlap = 0;
            }
            // Update best entry if this one has less overlap increase
            else if (overlapDiff < leastOverlap) {
                leastOverlap = overlapDiff;
                bestByOverlap = index;
            }
            // Handle tie-breaking based on secondary criteria
            else if (overlapDiff == leastOverlap) {
                OverlapEntry current = e;
                OverlapEntry best = entries[bestByOverlap];

                if (current.enlargement < best.enlargement ||
                    (current.enlargement == best.enlargement &&
                     current.originalArea < best.originalArea)) {
                    bestByOverlap = index;
                }
            }
        }

        return entries[bestByOverlap].id;

        //TODO ORIGINAL
//        OverlapEntry[] entries = new OverlapEntry[children];
//
//        double leastOverlap = Double.POSITIVE_INFINITY;
//        double me = Double.POSITIVE_INFINITY;
//        int best = -1;
//
//        // find combined region and enlargement of every entry and store it.
//        for (int child = 0; child < children; child++) {
//            OverlapEntry e = new OverlapEntry();
//
//            e.id = child;
//            e.original = mbr[child];
//            e.combined = mbr[child].combinedRegion(r);
//            e.originalArea = e.original.getArea();
//            e.combinedArea = e.combined.getArea();
//            e.enlargement = e.combinedArea - e.originalArea;
//            entries[child] = e;
//
//            if (e.enlargement < me) {
//                me = e.enlargement;
//                best = child;
//            } else if (e.enlargement == me && e.originalArea < entries[best].originalArea) {
//                best = child;
//            }
//        }
//
//        if (me < SpatialIndex.EPSILON || me > SpatialIndex.EPSILON) {
//            int iterations;
//
//            if (children > rTree.nearMinimumOverlapFactor) {
//                // sort entries in increasing order of enlargement.
//                Arrays.sort(entries, new OverlapEntryComparator());
//                iterations = rTree.nearMinimumOverlapFactor;
//            } else {
//                iterations = children;
//            }
//
//            // calculate overlap of most important original entries (near
//            // minimum overlap cost).
//            for (int index = 0; index < iterations; index++) {
//                double dif = 0.0;
//                OverlapEntry e = entries[index];
//
//                for (int child = 0; child < children; child++) {
//                    if (e.id != child) {
//                        double f = e.combined.getIntersectingArea(mbr[child]);
//                        if (f != 0.0)
//                            dif += f - e.original.getIntersectingArea(mbr[child]);
//                    }
//                } // for (cChild)
//
//                if (dif < leastOverlap) {
//                    leastOverlap = dif;
//                    best = index;
//                } else if (dif == leastOverlap) {
//                    if (e.enlargement == entries[best].enlargement) {
//                        // keep the one with least area.
//                        if (e.original.getArea() < entries[best].original.getArea())
//                            best = index;
//                    } else {
//                        // keep the one with least enlargement.
//                        if (e.enlargement < entries[best].enlargement)
//                            best = index;
//                    }
//                }
//            } // for (cIndex)
//        }
//
//        return entries[best].id;
    }

    // TODO SECOND IMPROVE
//    protected int findLeastOverlap(Region r) {
//        OverlapEntry[] entries = new OverlapEntry[children];
//
//        // First pass: calculate combined regions and enlargements for all entries
//        // Also find the entry with minimum enlargement (for early optimization)
//        double minEnlargement = Double.POSITIVE_INFINITY;
//        double minArea = Double.POSITIVE_INFINITY;
//        int bestByEnlargement = 0;
//
//        for (int child = 0; child < children; child++) {
//            OverlapEntry e = new OverlapEntry();
//            e.id = child;
//            e.original = mbr[child];
//            e.combined = mbr[child].combinedRegion(r);
//            e.originalArea = e.original.getArea();
//            e.combinedArea = e.combined.getArea();
//            e.enlargement = e.combinedArea - e.originalArea;
//            entries[child] = e;
//
//            // Track minimum enlargement entry (primary criteria)
//            // Break ties using smallest area (secondary criteria)
//            if (e.enlargement < minEnlargement ||
//                (e.enlargement == minEnlargement && e.originalArea < minArea)) {
//                minEnlargement = e.enlargement;
//                minArea = e.originalArea;
//                bestByEnlargement = child;
//            }
//        }
//
//        // Skip overlap calculation if we have a perfect fit (zero enlargement)
//        // or if the difference is significant enough that numerical issues won't affect result
//        if (Math.abs(minEnlargement) <= SpatialIndex.EPSILON) {
//            return bestByEnlargement;
//        }
//
//        // Second pass: calculate overlap increase for the most promising entries
//        int iterationCount;
//        double leastOverlap = Double.POSITIVE_INFINITY;
//        int bestByOverlap = bestByEnlargement;
//
//        // Determine how many entries to evaluate for detailed overlap calculations
//        if (children > rTree.nearMinimumOverlapFactor) {
//            // Sort entries by enlargement to focus on most promising candidates
//            Arrays.sort(entries, new OverlapEntryComparator());
//            iterationCount = rTree.nearMinimumOverlapFactor;
//        } else {
//            iterationCount = children;
//        }
//
//        // Calculate overlap change for the most promising entries
//        for (int i = 0; i < iterationCount; i++) {
//            OverlapEntry e = entries[i];
//            double overlapIncrease = 0.0;
//
//            // Calculate how much this entry's overlap with others would increase
//            for (int j = 0; j < children; j++) {
//                if (e.id != j) {
//                    double newOverlap = e.combined.getIntersectingArea(mbr[j]);
//                    double existingOverlap = e.original.getIntersectingArea(mbr[j]);
//
//                    if (newOverlap > 0.0) {
//                        overlapIncrease += (newOverlap - existingOverlap);
//                    }
//                }
//            }
//
//            // Select entry with minimum overlap increase
//            // Break ties using enlargement and area as secondary criteria
//            if (overlapIncrease < leastOverlap ||
//                (overlapIncrease == leastOverlap &&
//                 (e.enlargement < entries[bestByOverlap].enlargement ||
//                  (e.enlargement == entries[bestByOverlap].enlargement &&
//                   e.originalArea < entries[bestByOverlap].original.getArea())))) {
//                leastOverlap = overlapIncrease;
//                bestByOverlap = i;
//            }
//        }
//
//        return entries[bestByOverlap].id;
//    }


    /**
      * Updates this node and its ancestors after a child node has been modified.
      * This method handles the critical task of maintaining tree consistency by:
      * 1. Updating the Minimum Bounding Rectangle (MBR) of the modified child node
      * 2. Recalculating this node's MBR if the child's changes affect it
      * 3. Updating document reference collections if present
      * 4. Writing changes to storage
      * 5. Recursively propagating adjustments up the tree hierarchy
      *
      * The MBR recalculation is triggered if either:
      * - The new child MBR is not fully contained in this node's MBR
      * - The old child MBR was touching this node's MBR boundaries
      *
      * @param n The modified child node requiring adjustment
      * @param pathBuffer Stack tracking the path from root to this node for recursive updates
      */
    public void adjustTree(BaseNode n, Stack<Integer> pathBuffer) {
//        rTree.stats.adjustments++;
//
//        int child = findChildIndex(n.identifier);
//        boolean recalc = !nodeMBR.contains(n.nodeMBR) || nodeMBR.touches(mbr[child]);
//
//        // Update child MBR by direct reference (no need to clone)
//        mbr[child] = n.nodeMBR;
//
//        // Update document references if present
//        if (n.doc != null) {
//            docList[child] = n.doc;
//        }
//
//        // Recalculate MBR if necessary
//        if (recalc) {
//            recalculateMBR();
//        }
//
//        // Update document collection if needed
//        if (n.doc != null && docList != null && docList.length == children) {
//            doc.clear();
//            for (int i = 0; i < children; i++) {
//                if (docList[i] != null) {
//                    doc.addAll(docList[i]);
//                }
//            }
//        }
//
//        // Write updated node to storage
//        rTree.writeNode(this);
//
//        // Continue adjustment up the tree if necessary
//        if (recalc && !pathBuffer.isEmpty()) {
//            int parent = pathBuffer.pop();
//            BaseIndex p = (BaseIndex) rTree.readNode(parent);
//            p.adjustTree(this, pathBuffer);
//        }

        //TODO IMPROVED

        rTree.stats.adjustments++;

        // Find the child index more efficiently
        int childIndex = findChildIndex(n.identifier);

        // Check if MBR recalculation is needed:
        // 1. The new child MBR is not contained in this node's MBR
        // 2. The old child MBR touches the boundary of this node's MBR
        boolean needsRecalculation = !nodeMBR.contains(n.nodeMBR) || nodeMBR.touches(mbr[childIndex]);

        // Update the child's MBR (avoid unnecessary cloning if possible)
        mbr[childIndex] = n.nodeMBR; // Direct reference assignment is faster

        // Update document references if available
        if(rTree.isDocumentAware()) {
            childDocumentSets[childIndex] = (HashSet<Integer>) n.nodeDocuments;
        }

        // Recalculate this node's MBR if necessary
        if (needsRecalculation) {
            recalculateMBR(); // Use the dedicated helper method
        }

        if(rTree.isDocumentAware()) {
            // Update document collection if needed
            if (n.nodeDocuments != null && childDocumentSets != null && childDocumentSets.length == children) {
                nodeDocuments.clear(); // Start fresh to avoid duplicates
                for (int i = 0; i < children; i++) {
                    if (childDocumentSets[i] != null) {
                        nodeDocuments.addAll(childDocumentSets[i]);
                    }
                }
            }
        }


        // Write updated node to storage
        rTree.writeNode(this);

        // Continue adjustment up the tree if necessary
        if (needsRecalculation && !pathBuffer.empty()) {
            int parentId = pathBuffer.pop();
            BaseIndex parentNode = (BaseIndex) rTree.readNode(parentId);
            parentNode.adjustTree(this, pathBuffer);
        }


        //TODO ORIGINAL
//        rTree.stats.adjustments++;
//
//        // find entry pointing to old node;
//        int child;
//        for (child = 0; child < children; child++) {
//            if (identifiers[child] == n.identifier)
//                break;
//        }
//
//        // MBR needs recalculation if either:
//        // 1. the NEW child MBR is not contained.
//        // 2. the OLD child MBR is touching.
//        boolean b = nodeMBR.contains(n.nodeMBR);
//        boolean recalc = (!b) ? true : nodeMBR.touches(mbr[child]);
//
//        mbr[child] = (Region) n.nodeMBR.clone();
//
//        if (recalc) {
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                nodeMBR.low[dim] = Double.POSITIVE_INFINITY;
//                nodeMBR.high[dim] = Double.NEGATIVE_INFINITY;
//
//                for (child = 0; child < children; child++) {
//                    nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], mbr[child].low[dim]);
//                    nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], mbr[child].high[dim]);
//                }
//            }
//        }
//
//        rTree.writeNode(this);
//
//        if (recalc && !pathBuffer.empty()) {
//            int parent = pathBuffer.pop();
//            BaseIndex p = (BaseIndex) rTree.readNode(parent);
//            p.adjustTree(this, pathBuffer);
//        }
    }


    /**
      * Adjusts the tree structure after a node split operation to maintain R-tree integrity.
      * This method handles the complex task of:
      * 1. Updating the existing node n1's Minimum Bounding Rectangle (MBR)
      * 2. Integrating the new node n2 into the tree structure
      * 3. Propagating MBR adjustments up the tree hierarchy as needed
      * 4. Maintaining document associations if present
      * 5. Managing overflow conditions to prevent infinite splits
      *
      * @param n1 The original node that was split (retains its identifier)
      * @param n2 The new node created from the split operation
      * @param pathBuffer Stack tracking the traversal path from root to current node
      * @param overflowTable Boolean array marking nodes that have previously overflowed
      */
    public void adjustTree(BaseNode n1, BaseNode n2, Stack<Integer> pathBuffer, boolean[] overflowTable) {
//        rTree.stats.adjustments++;
//
//        // Find the index of the existing child node
//        int child = findChildIndex(n1.identifier);
//
//        // Check if we need to recalculate the MBR
//        boolean recalc = !nodeMBR.contains(n1.nodeMBR) || nodeMBR.touches(mbr[child]);
//
//        // Update child's MBR (direct assignment, no clone needed)
//        mbr[child] = n1.nodeMBR;
//
//        // Update document information if available
//        if (n1.doc != null) {
//            docList[child] = n1.doc;
//        }
//
//        // Recalculate MBR if necessary
//        if (recalc) {
//            recalculateMBR();
//        }
//
//        // Update document collection if document information is available
//        if (n1.doc != null && docList != null && docList.length == children) {
//            doc.clear(); // Start fresh to avoid duplicates
//            for (int i = 0; i < children; i++) {
//                if (docList[i] != null) {
//                    doc.addAll(docList[i]);
//                }
//            }
//        }
//
//        // Insert the second node (from split) into the tree
//        boolean adjusted;
//        if (n2.doc != null) {
//            // Use document-aware insertion if document information is available
//            adjusted = insertData(null, n2.nodeMBR, n2.identifier, pathBuffer, overflowTable, n2.doc);
//        } else {
//            // Use standard insertion if no document information is available
//            adjusted = insertData(null, n2.nodeMBR, n2.identifier, pathBuffer, overflowTable);
//        }
//
//        // Continue adjustment up the tree if necessary
//        if (!adjusted && recalc && !pathBuffer.isEmpty()) {
//            int parent = pathBuffer.pop();
//            BaseIndex p = (BaseIndex) rTree.readNode(parent);
//            p.adjustTree(this, pathBuffer);
//        }

        //TODO SECOND IMPROVE

        rTree.stats.adjustments++;

        // Find entry pointing to old node using dedicated helper method
        int childIndex = findChildIndex(n1.identifier);

        // Check if MBR recalculation is needed:
        // 1. The new child MBR is not contained in this node's MBR
        // 2. The old child MBR touches the boundary of this node's MBR
        boolean needsRecalculation = !nodeMBR.contains(n1.nodeMBR) || nodeMBR.touches(mbr[childIndex]);

        // Update the child's MBR - avoid cloning if possible for better performance
        mbr[childIndex] = n1.nodeMBR; // Direct reference is faster if the objects are immutable
        if(rTree.isDocumentAware()) {
            childDocumentSets[childIndex] = (HashSet<Integer>) n1.nodeDocuments;
        }

        // Use dedicated helper method for MBR recalculation
        if (needsRecalculation) {
            recalculateMBR();
        }

        if(rTree.isDocumentAware()) {
            // Update document collection if needed
            nodeDocuments.clear(); // Start fresh to avoid duplicates
            for (int i = 0; i < children; i++) {
                if (childDocumentSets[i] != null) {
                    nodeDocuments.addAll(childDocumentSets[i]);
                }
            }
        }

        // Insert the new node (from split) - no need to clone if n2.nodeMBR is immutable
        boolean adjusted = insertData(null, n2.nodeMBR, n2.identifier, pathBuffer, overflowTable);

        // Continue adjustment up the tree only if necessary:
        // - Not already adjusted by insertData
        // - Recalculation was needed
        // - There's a parent in the path buffer
        if (!adjusted && needsRecalculation && !pathBuffer.empty()) {
            int parentId = pathBuffer.pop();
            BaseIndex parentNode = (BaseIndex) rTree.readNode(parentId);
            parentNode.adjustTree(this, pathBuffer);
        }


        // TODO ORIGINAL
//        rTree.stats.adjustments++;
//
//        // find entry pointing to old node;
//        int child;
//        for (child = 0; child < children; child++) {
//            if (identifiers[child] == n1.identifier)
//                break;
//        }
//
//        // MBR needs recalculation if either:
//        // 1. the NEW child MBR is not contained.
//        // 2. the OLD child MBR is touching.
//        boolean b = nodeMBR.contains(n1.nodeMBR);
//        boolean recalc = (!b) ? true : nodeMBR.touches(mbr[child]);
//
//        mbr[child] = (Region) n1.nodeMBR.clone();
//
//        if (recalc) {
//            for (int dim = 0; dim < rTree.dimension; dim++) {
//                nodeMBR.low[dim] = Double.POSITIVE_INFINITY;
//                nodeMBR.high[dim] = Double.NEGATIVE_INFINITY;
//
//                for (child = 0; child < children; child++) {
//                    nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], mbr[child].low[dim]);
//                    nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], mbr[child].high[dim]);
//                }
//            }
//        }
//
//        // No write necessary here. insertData will write the node if needed.
//        // m_pTree.writeNode(this);
//
//        boolean adjusted = insertData(null, (Region) n2.nodeMBR.clone(), n2.identifier, pathBuffer, overflowTable);
//
//        // if n2 is contained in the node and there was no split or reinsert,
//        // we need to adjust only if recalculation took place.
//        // In all other cases insertData above took care of adjustment.
//        if (!adjusted && recalc && !pathBuffer.empty()) {
//            int parent = pathBuffer.pop();
//            BaseIndex p = (BaseIndex) rTree.readNode(parent);
//            p.adjustTree(this, pathBuffer);
//        }
    }


    /**
     * Finds the index of a child node with the given identifier.
     * This method is used during tree adjustments to locate specific child entries.
     *
     * @param identifier The unique identifier of the child node to find
     * @return The index of the child in this node's arrays
     * @throws IllegalStateException if the child with the given identifier isn't found
     */
    private int findChildIndex(int identifier) {
        // Use direct array access with early return for better performance
        for (int i = 0; i < children; i++) {
            if (identifiers[i] == identifier) {
                return i;
            }
        }
        throw new IllegalStateException("Child with identifier " + identifier + " not found in node " + this.identifier);
    }

    /**
     * Recalculates the node's Minimum Bounding Rectangle (MBR) to tightly
     * contain all child MBRs. This is a performance-critical method that's
     * called during tree adjustments.
     */
    private void recalculateMBR() {
        // Initialize boundaries with first child's MBR if available
        if (children > 0) {
            System.arraycopy(mbr[0].low, 0, nodeMBR.low, 0, rTree.dimension);
            System.arraycopy(mbr[0].high, 0, nodeMBR.high, 0, rTree.dimension);

            // Expand boundaries to include remaining children
            for (int child = 1; child < children; child++) {
                for (int dim = 0; dim < rTree.dimension; dim++) {
                    nodeMBR.low[dim] = Math.min(nodeMBR.low[dim], mbr[child].low[dim]);
                    nodeMBR.high[dim] = Math.max(nodeMBR.high[dim], mbr[child].high[dim]);
                }
            }
        } else {
            // Handle edge case of a node with no children
            for (int dim = 0; dim < rTree.dimension; dim++) {
                nodeMBR.low[dim] = 0;
                nodeMBR.high[dim] = 0;
            }
        }
    }



    /**
     * This class is used to store the enlargement of a region when combined with
     * another region.
     */
    static class OverlapEntry {
        int id;
        double enlargement;
        Region original;
        Region combined;
        double originalArea;
        double combinedArea;
    }

    /**
     * This class is used to compare two OverlapEntry objects based on their
     * enlargement.
     */
    static class OverlapEntryComparator implements Comparator<OverlapEntry> {
        @Override
        public int compare(OverlapEntry o1, OverlapEntry o2) {
            return Double.compare(o1.enlargement, o2.enlargement);
        }
    }
}

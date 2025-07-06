package org.ual.spatialindex.spatialindex;

import java.util.Comparator;

public class NNEntryPairComparator implements Comparator<NNEntryPair> {
    @Override
    public int compare(NNEntryPair pair1, NNEntryPair pair2) {
        // First compare by combinedCost (primary sorting criteria)
        int result = Double.compare(pair1.combinedCost, pair2.combinedCost);
        if (result != 0) return result;

        // If combined costs are equal, compare by spatial cost
        result = Double.compare(pair1.spatialCost, pair2.spatialCost);
        if (result != 0) return result;

        // If spatial costs are also equal, compare by textual cost
        return Double.compare(pair1.textualCost, pair2.textualCost);
    }
}

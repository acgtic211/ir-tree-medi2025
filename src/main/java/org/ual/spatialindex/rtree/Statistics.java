package org.ual.spatialindex.rtree;

import org.ual.spatialindex.rtreebase.BaseStatistics;

public class Statistics extends BaseStatistics {
    public Statistics(BaseStatistics s) {
        super(s);
    }

    public Statistics() {
        super();
    }

    @Override
    public BaseStatistics clone() {
        return new Statistics(this);
    }
}

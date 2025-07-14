package org.ual.spatialindex.spatialindex;

import org.ual.documentindex.IDocumentIndex;
import org.ual.querytype.AggregateSKNNQuery;
import org.ual.querytype.SKJoinQuery;
import org.ual.querytype.SKNNQuery;

import java.util.List;
import java.util.Map;

public interface ISpatioTextualIndex {
    List<AggregateSKNNQuery.Result> gnnkBaseline(IDocumentIndex invertedFile, AggregateSKNNQuery gnnkQuery, int topk);
    List<AggregateSKNNQuery.Result> sgnnkBaseline(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk);
    List<AggregateSKNNQuery.Result> gnnk(IDocumentIndex invertedFile, AggregateSKNNQuery gnnkQuery, int topk);
    List<AggregateSKNNQuery.Result> sgnnk(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk);
    Map<Integer, List<AggregateSKNNQuery.Result>> sgnnkExtended(IDocumentIndex invertedFile, AggregateSKNNQuery sgnnkQuery, int topk);

    List<SKNNQuery.Result> booleanRangeQuery(IDocumentIndex invertedFile, SKNNQuery query, float radius);
    List<SKNNQuery.Result> booleanKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk);
    List<SKNNQuery.Result> topkKnnQuery(IDocumentIndex invertedFile, SKNNQuery query, int topk);

    int getVisitedNodes();


    List<SKJoinQuery.Result> selfJoinSKQueryBestFirst(IDocumentIndex textualIndex, SKJoinQuery q, float spatialDistance, float textualSimilarity, boolean adjustTextualThreshold);
    List<SKJoinQuery.Result> selfJoinSKQueryTestWithPlainSweep(IDocumentIndex textualIndex, SKJoinQuery q, float spatialDistance, float textualSimilarity, boolean adjustTextualThreshold);
    List<SKJoinQuery.Result> selfJoinSKQueryRecursive(IDocumentIndex textualIndex, SKJoinQuery q, float spatialDistance, float textualSimilarity, boolean adjustTextualThreshold, boolean usePlainSweep);
    void setAlphaDistribution(float alphaDistribution);


}

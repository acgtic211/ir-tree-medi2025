package org.ual.utils.stats;

public class QueryStatsData {
    public String queryType;
    public String value;

    public double totalTime;
    public double averageTime;
    public double averageNodesVisited; //numOfVisitedNodes
    public double averageSpatialCost;
    public double averageIRCost;
}

package org.ual.query;

import org.ual.spatialindex.spatialindex.Point;

import java.util.ArrayList;
import java.util.List;

public class Query {
    public int id;
    public double weight;
    public Point location;
    public List<Integer> keywords;
    public List<Double> keywordWeights;

    //TEST
    QueryResult result;

    public Query(int id) {
        this.id = id;
        this.keywords = new ArrayList<>();
        this.keywordWeights = new ArrayList<>();
    }

    public Query(int id, double weight, Point location, List<Integer> keywords, List<Double> keywordWeights) {
        this.id = id;
        this.weight = weight;
        this.location = location;
        this.keywords = keywords;
        this.keywordWeights = keywordWeights;
    }

    public Query(int queryId, Point point, List<Integer> keywords, List<Double> keywordWeights) {
        this.id = queryId;
        this.location = point;
        this.keywords = keywords != null ? new ArrayList<>(keywords) : new ArrayList<>();
        this.keywordWeights = keywordWeights != null ? new ArrayList<>(keywordWeights) : new ArrayList<>();
    }

    // TODO This is a pure spatial query, no weights.
    @Deprecated
    public Query(int id, Point location, List<Integer> keywords) {
        this.id = id;
        this.location = location;
        this.keywords = keywords;
        this.keywordWeights = new ArrayList<>(); // Initialize keywordWeights
    }

    public Query(Query query) {
        this.id = query.id;
        this.weight = query.weight;
        this.location = query.location;

        if (query.keywords != null) {
            this.keywords = new ArrayList<>(query.keywords);
        } else {
            this.keywords = new ArrayList<>(); // Initialize as empty list if source is null
        }

        if (query.keywordWeights != null) {
            this.keywordWeights = new ArrayList<>(query.keywordWeights);
        } else {
            this.keywordWeights = new ArrayList<>(); // Initialize as empty list if source is null
        }

        this.result = query.result;
    }



    @Override
    public String toString() {
        return "Query{" +
                "id=" + id +
                ", weight=" + weight +
                ", location=" + location +
                ", keywords=" + keywords +
                ", keywordWeights=" + keywordWeights +
                '}';
    }
}

package org.ual.querygeneration;

import org.ual.query.Query;
import org.ual.querytype.SKJoinQuery;
import org.ual.querytype.SKNNQuery;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.spatialindex.Point;

import java.util.ArrayList;
import java.util.List;

public class SKNNQueryGenerator extends QueryGenerator {

    public SKNNQueryGenerator(int seed, DatasetParameters parameters) {
        super(seed, parameters);
    }

    public List<SKNNQuery> generateBooleanKNNQueries(int numQueries, int numKeywords, double querySpaceAreaPercentage, double keywordSpaceSizePercentage) {
        resetRandomSeed();
        List<SKNNQuery> bkQueries = new ArrayList<>();

        for (int queryId = 0; queryId < numQueries; queryId++) {
            double latitudeSpan = (parameters.latitudeEnd - parameters.latitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100);
            double longtitudeSpan = (parameters.longitudeEnd - parameters.longitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100);

            double centroidLatitude = parameters.latitudeStart + RANDOM.nextDouble() * (parameters.latitudeEnd - parameters.latitudeStart);
            double centroidLongtitude = parameters.longitudeStart + RANDOM.nextDouble() * (parameters.longitudeEnd - parameters.longitudeStart);

            int keywordSpaceSpan = (int) Math.ceil(parameters.uniqueKeywords * keywordSpaceSizePercentage / 100.0);
            int keywordSpaceMiddle = RANDOM.nextInt(parameters.uniqueKeywords - keywordSpaceSpan + 1);

            // TODO: Change creation method
            Query query = createTopKQuery(queryId, numKeywords, keywordSpaceMiddle, keywordSpaceSpan, centroidLatitude,
                    centroidLongtitude, latitudeSpan, longtitudeSpan, parameters.topkWords);
            // TESTING
//            if(queryId < 5) {
//                query.keywords.clear();
//                query.keywords.add(1);
//                //query.location = new Point(new double[]{106, -6});
//            }
//            query.keywords.clear();
//            query.keywords.add(1);
            //System.out.println("Query: " + query.toString());

//            SKNNQuery bkQuery = new SKNNQuery(queryId);
//            bkQuery.setKNNKQuery(query);
            SKNNQuery bkQuery = new SKNNQuery(query);
            bkQueries.add(bkQuery);
        }

        return bkQueries;
    }

    public List<SKNNQuery> generateTopKNNQueries(int numQueries, int numberOfKeywords, double querySpaceAreaPercentage, double keywordSpaceSizePercentage) {
        resetRandomSeed();
        List<SKNNQuery> tkQueries = new ArrayList<>();

        // Generate QueryID, Point(X, Y) and List<Int> Keywords
        for (int queryId = 0; queryId < numQueries; queryId++) {
            double latitudeSpan = (parameters.latitudeEnd - parameters.latitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100);
            double longitudeSpan = (parameters.longitudeEnd - parameters.longitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100);

            double centroidLatitude = parameters.latitudeStart + RANDOM.nextDouble() * (parameters.latitudeEnd - parameters.latitudeStart);
            double centroidLongitude = parameters.longitudeStart + RANDOM.nextDouble() * (parameters.longitudeEnd - parameters.longitudeStart);

            int keywordSpaceSpan = (int) Math.ceil(parameters.uniqueKeywords * keywordSpaceSizePercentage / 100.0);   // Added Math.ceil to fix rounding issue to 0
            int keywordSpaceMiddle = RANDOM.nextInt(parameters.uniqueKeywords - keywordSpaceSpan + 1);

            //double queryWeight = 1.0;
            // TODO: Check creation method
            //Query query = createKWQuery(queryId, queryWeight, numberOfKeywords, keywordSpaceMiddle, keywordSpaceSpan, centroidLatitude, centroidLongitude, latitudeSpan, longitudeSpan);
            Query query = createTopKQuery(queryId, numberOfKeywords, keywordSpaceMiddle, keywordSpaceSpan, centroidLatitude,
                    centroidLongitude, latitudeSpan, longitudeSpan, parameters.topkWords);

            // Test
//            query.keywords.clear();
//            query.keywords.add(1);

//            SKNNQuery tkQuery = new SKNNQuery(queryId);
//            tkQuery.setKNNKQuery(query);
            SKNNQuery tkQuery = new SKNNQuery(query);
            tkQueries.add(tkQuery);
        }

        return tkQueries;
    }

    public List<SKNNQuery> generateBooleanRangeQueries(int numQueries, int numberOfKeywords, double querySpaceAreaPercentage, double keywordSpaceSizePercentage) {
        resetRandomSeed();
        List<SKNNQuery> brQueries = new ArrayList<>();

        // Generate QueryID, Point(X, Y) and List<Int> Keywords
        for (int queryId = 0; queryId < numQueries; queryId++) {
            double latitudeSpan = (parameters.latitudeEnd - parameters.latitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100.0);
            double longitudeSpan = (parameters.longitudeEnd - parameters.longitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100.0);

            double centroidLatitude = parameters.latitudeStart + RANDOM.nextDouble() * (parameters.latitudeEnd - parameters.latitudeStart);
            double centroidLongitude = parameters.longitudeStart + RANDOM.nextDouble() * (parameters.longitudeEnd - parameters.longitudeStart);

            int keywordSpaceSpan = (int) Math.ceil(parameters.uniqueKeywords * keywordSpaceSizePercentage / 100.0);
            int keywordSpaceMiddle = RANDOM.nextInt(parameters.uniqueKeywords - keywordSpaceSpan + 1);

            //double queryWeight = 1.0;
            // TODO: Check creation method
            //Query query = createKWQuery(queryId, queryWeight, numberOfKeywords, keywordSpaceMiddle, keywordSpaceSpan, centroidLatitude, centroidLongitude, latitudeSpan, longitudeSpan);
            Query query = createTopKQuery(queryId, numberOfKeywords, keywordSpaceMiddle, keywordSpaceSpan, centroidLatitude,
                    centroidLongitude, latitudeSpan, longitudeSpan, parameters.topkWords);

//            SKNNQuery brQuery = new SKNNQuery(queryId);
//            brQuery.setKNNKQuery(query);
            SKNNQuery brQuery = new SKNNQuery(query);
            brQueries.add(brQuery);
        }

        return brQueries;
    }

    // TODO: Check if this is correct
//    public List<SKJoinQuery> generateJoinSKQueries(int numQueries, int numberOfKeywords, double querySpaceAreaPercentage, double keywordSpaceSizePercentage) {
//        resetRandomSeed();
//        List<SKJoinQuery> joinQueries = new ArrayList<>();
//
//        for (int queryId = 0; queryId < numQueries; queryId++) {
//            // Use varied region sizes to capture different spatial densities
//            double regionVariation = 0.5 + RANDOM.nextDouble(); // 0.5 to 1.5 multiplier
//            double latitudeSpan = (parameters.latitudeEnd - parameters.latitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100) * regionVariation;
//            double longitudeSpan = (parameters.longitudeEnd - parameters.longitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100) * regionVariation;
//
//            // Focus on different areas of the dataset
//            double areaFocus = queryId / (double) numQueries;
//            double centroidLatitude = parameters.latitudeStart + areaFocus * (parameters.latitudeEnd - parameters.latitudeStart);
//            double centroidLongitude = parameters.longitudeStart + areaFocus * (parameters.longitudeEnd - parameters.longitudeStart);
//
//            // Add some randomness within the focused area
//            double focusRadius = Math.min(latitudeSpan, longitudeSpan);
//            centroidLatitude += (RANDOM.nextDouble() - 0.5) * focusRadius;
//            centroidLongitude += (RANDOM.nextDouble() - 0.5) * focusRadius;
//
//            // Ensure bounds
//            centroidLatitude = Math.max(parameters.latitudeStart + latitudeSpan/2,
//                              Math.min(parameters.latitudeEnd - latitudeSpan/2, centroidLatitude));
//            centroidLongitude = Math.max(parameters.longitudeStart + longitudeSpan/2,
//                               Math.min(parameters.longitudeEnd - longitudeSpan/2, centroidLongitude));
//
//            // Vary keyword space distribution
//            int keywordSpaceSpan = (int) Math.ceil(parameters.uniqueKeywords * keywordSpaceSizePercentage / 100.0);
//            // Use different keyword ranges for different queries
//            int keywordOffset = (queryId * keywordSpaceSpan / 3) % (parameters.uniqueKeywords - keywordSpaceSpan + 1);
//            int keywordSpaceMiddle = keywordOffset;
//
//            Query query = createSelfJoinQuery(queryId, numberOfKeywords, keywordSpaceMiddle, keywordSpaceSpan,
//                                        centroidLatitude, centroidLongitude, latitudeSpan, longitudeSpan, parameters.topkWords);
//
//            SKJoinQuery joinQuery = new SKJoinQuery(query);
//            joinQueries.add(joinQuery);
//        }
//
//        return joinQueries;
//    }


    public List<SKJoinQuery> generateJoinSKQueries(int numQueries, int numberOfKeywords, double querySpaceAreaPercentage, double keywordSpaceSizePercentage) {
        resetRandomSeed();
        List<SKJoinQuery> joinQueries = new ArrayList<>();
        //Point[] densePoints = parameters.topkPoints;

        for (int queryId = 0; queryId < numQueries; queryId++) {
            // Select a dense point as the centroid
            //Point centroid = densePoints[queryId % densePoints.length];
            double latitudeSpan = (parameters.latitudeEnd - parameters.latitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100);
            double longitudeSpan = (parameters.longitudeEnd - parameters.longitudeStart) * Math.sqrt(querySpaceAreaPercentage / 100);

            double centroidLatitude = parameters.latitudeStart + RANDOM.nextDouble() * (parameters.latitudeEnd - parameters.latitudeStart);
            double centroidLongitude = parameters.longitudeStart + RANDOM.nextDouble() * (parameters.longitudeEnd - parameters.longitudeStart);


            // Vary keyword space distribution
            int keywordSpaceSpan = (int) Math.ceil(parameters.uniqueKeywords * keywordSpaceSizePercentage / 100.0);
            int keywordSpaceMiddle = RANDOM.nextInt(parameters.uniqueKeywords - keywordSpaceSpan + 1);

            //int[] keywords = new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 }; // Use a fixed set of keywords for joins

            Query query = createTopKQuery(queryId, numberOfKeywords, keywordSpaceMiddle, keywordSpaceSpan,
                                          centroidLatitude, centroidLongitude, latitudeSpan, longitudeSpan, parameters.topkWords);

            SKJoinQuery joinQuery = new SKJoinQuery(query);
            joinQueries.add(joinQuery);
        }

        return joinQueries;
    }
}

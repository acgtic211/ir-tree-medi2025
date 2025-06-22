package org.ual.document;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.storage.IStore;
import org.ual.spatialindex.storage.Weight;
import org.ual.spatialindex.storage.WeightEntry;
import org.ual.utils.main.StatisticsLogic;

import java.io.FileReader;
import java.io.LineNumberReader;
import java.util.*;

public class WeightCompute {
    private static final Logger logger = LogManager.getLogger(WeightCompute.class);


    /**
     * Generates a Weighted Keyword list from an input file (ex. words.txt).
     * This will populate {@code weightList} with {@code Weight} objects, which contains a {@code docID} and a collection of terms and their weights.
     *
     * The source file utils.Parameters contains some variables specific to the dataset. Edit these parameters if necessary.
     *
     * @param wordsFile
     * @param weightList
     */
    @Deprecated
    public static void ComputeTermWeights(String wordsFile, IStore weightList) {
        double lmd = 0.2; // smoothing factor

        // Contains <term, frequency> pairs for each term in the input file
        ArrayList<String[]> lines = new ArrayList<>();
        // Term Frequency dictionary
        HashMap<String, Integer> wordsFreq = new HashMap<>();
        // Weights per term
        ArrayList<WeightEntry> wordWeights = new ArrayList<>();

        long initMem = StatisticsLogic.getClearedMem();
        long startTime = System.currentTimeMillis();
        try {
            LineNumberReader lr = new LineNumberReader(new FileReader(wordsFile));
            int totalLength = 0;
            double maxWeight = 0;

            String line = lr.readLine();    // 0,1,2,3,4,5
            while (line != null) {
                String[] cols = line.split(",");    // [0,1,2,3,4,5]
                lines.add(cols);
                for (int i = 1; i < cols.length; i++) {
                    totalLength++;
                    if (wordsFreq.containsKey(cols[i])) {
                        int count = wordsFreq.get(cols[i]);
                        wordsFreq.put(cols[i], count + 1);
                    } else {
                        wordsFreq.put(cols[i], 1);
                    }
                }
                line = lr.readLine();
            }
            lr.close();

            // Calculate term weight based on total term frequency
            for (String[] cols : lines) {
                // Contains <term, frequency> pairs for each term in individual document
                HashMap<String, Integer> sent = new HashMap<>();
                String wordID = cols[0];

                for (int i = 1; i < cols.length; i++) {
                    if (sent.containsKey(cols[i])) {
                        int count = sent.get(cols[i]);
                        sent.put(cols[i], count + 1);
                    } else {
                        sent.put(cols[i], 1);
                    }
                }

                Iterator<Map.Entry<String, Integer>> iter = sent.entrySet().iterator();
                String buf = "";
                while (iter.hasNext()) {
                    Map.Entry<String, Integer> entry = iter.next();
                    String word = entry.getKey();
                    double termFreqInRow = entry.getValue();	// Term frequency in this row
                    double termTotalFreq = wordsFreq.get(word);			// Term frequency in all documents

                    double weight = (1 - lmd) * termFreqInRow / (cols.length - 1)
                            + lmd * termTotalFreq / totalLength;
                    weight = Math.pow(weight, termFreqInRow);
                    wordWeights.add(new WeightEntry(Integer.parseInt(word), weight));
                    buf += word + " " + weight + ",";
                    maxWeight = Math.max(maxWeight, weight);
                }
                buf = buf.substring(0, buf.length() - 1);
                logger.debug("WordID: {}, Weight: {}", wordID, buf);

                weightList.write(new Weight(Integer.parseInt(wordID), new ArrayList<>(wordWeights)));
                //weightList.write(Integer.parseInt(wordID), wordWeights);
                wordWeights.clear();
            }
        } catch (Exception e) {
            logger.error("Error while operating with weight file.", e);
        }
        long stopTime = System.currentTimeMillis();
        long endMem = StatisticsLogic.getMemUsed(); // Memory without cleaning
        StatisticsLogic.weightIndexPeakMemUsed = (endMem - initMem);
        StatisticsLogic.weightIndexMemUsed = (StatisticsLogic.getClearedMem() - initMem);
        StatisticsLogic.weightIndexBuildTime = (stopTime - startTime);

        logger.info("Weight processing done in: {} ms", StatisticsLogic.weightIndexBuildTime);
        logger.info("Weights peak memory usage: {} Megabytes", (StatisticsLogic.weightIndexPeakMemUsed/1024)/1024);
        logger.info("Weights clean memory usage: {} Megabytes", (StatisticsLogic.weightIndexMemUsed/1024)/1024);
        //long testMem = StatisticsLogic.getMemUsed();

//        logger.info("Weights memory usage: {} Megabytes", ((endMem - initMem)/1024)/1024);
//        logger.info("Weights clean memory usage: {} Megabytes", ((testMem)/1024)/1024);
    }


    /**
     * Generates a Weighted Keyword list from an input file (ex. words.txt).
     * This will populate {@code weightList} with {@code Weight} objects, which contains a {@code docID} and a collection of terms and their weights.
     *
     * The source file utils.Parameters contains some variables specific to the dataset. Edit these parameters if necessary.
     *
     * @param wordsFile filepath
     * @param weightList list of weights
     */
    @Deprecated
    public static void ComputeTermWeights(String wordsFile, List<Weight> weightList) {
        double lmd = 0.2; // smoothing factor

        // Contains <term, frequency> pairs for each term in the input file
        ArrayList<String[]> lines = new ArrayList<>();
        // Term Frequency dictionary
        HashMap<String, Integer> wordsFreq = new HashMap<>();
        // Weights per term
        ArrayList<WeightEntry> wordWeights = new ArrayList<>();


        try {
            LineNumberReader lr = new LineNumberReader(new FileReader(wordsFile));
            int totalLength = 0;
            double maxWeight = 0;

            long start = System.currentTimeMillis();

            String line = lr.readLine();    // 0,1,2,3,4,5
            while (line != null) {
                String[] cols = line.split(",");    // [0,1,2,3,4,5]
                lines.add(cols);
                for (int i = 1; i < cols.length; i++) {
                    totalLength++;
                    if (wordsFreq.containsKey(cols[i])) {
                        int count = wordsFreq.get(cols[i]);
                        wordsFreq.put(cols[i], count + 1);
                    } else {
                        wordsFreq.put(cols[i], 1);
                    }
                }
                line = lr.readLine();
            }
            lr.close();

            // Calculate term weight based on total term frequency
            for (String[] cols : lines) {
                // Contains <term, frequency> pairs for each term in individual document
                HashMap<String, Integer> sent = new HashMap<>();
                String wordID = cols[0];

                for (int i = 1; i < cols.length; i++) {
                    if (sent.containsKey(cols[i])) {
                        int count = sent.get(cols[i]);
                        sent.put(cols[i], count + 1);
                    } else {
                        sent.put(cols[i], 1);
                    }
                }

                Iterator<Map.Entry<String, Integer>> iter = sent.entrySet().iterator();
                String buf = "";
                while (iter.hasNext()) {
                    Map.Entry<String, Integer> entry = iter.next();
                    String word = entry.getKey();
                    double termFreqInRow = entry.getValue();	// Term frequency in this row
                    double termTotalFreq = wordsFreq.get(word);			// Term frequency in all documents

                    double weight = (1 - lmd) * termFreqInRow / (cols.length - 1)
                            + lmd * termTotalFreq / totalLength;
                    weight = Math.pow(weight, termFreqInRow);
                    wordWeights.add(new WeightEntry(Integer.parseInt(word), weight));
                    buf += word + " " + weight + ",";
                    maxWeight = Math.max(maxWeight, weight);
                }
                buf = buf.substring(0, buf.length() - 1);
                logger.debug("WordID: {}, Weight: {}", wordID, buf);
                //System.out.println(wordID + "," + buf);

                weightList.add(new Weight(Integer.parseInt(wordID), wordWeights));
                wordWeights.clear();
            }
            long end = System.currentTimeMillis();
            logger.info("Weight processing done in: {} ms", (end - start));
        } catch (Exception e) {
            logger.error("Error while operating with weight file.", e);
        }

    }



    /**
      * Generates a Weighted Keyword list from an input file by processing document terms and calculating their weights.
      * This will populate {@code weightList} with {@code Weight} objects, each containing a {@code docID} and a collection
      * of terms with their computed weights using a smoothing-based approach:
      * <p>
      * weight = (1 - λ) * (tf_d/|d|) + λ * (tf_c/|c|)
      * final_weight = weight^tf_d
      * <p>
      * where:
      * <ul>
      * <li>λ (smoothingFactor): balance between local and collection weights [0,1]
      * <li>tf_d: term frequency in current document
      * <li>|d|: total terms in current document
      * <li>tf_c: term frequency in entire collection
      * <li>|c|: total terms in collection
      * </ul>
      *
      * @param wordsFile path to input file containing document terms in CSV format (docID,term1,term2,...)
      * @param weightList storage interface for persisting computed weights
      * @param smoothingFactor value between 0 and 1 that balances local and global term frequencies
      */
    public static void ComputeTermWeights(String wordsFile, IStore weightList, double smoothingFactor) {
         // Contains <term, frequency> pairs for each term in the input file
         List<String[]> documentLines = new ArrayList<>();
         // Term Frequency dictionary
         Map<String, Integer> globalTermFrequency = new HashMap<>();

         long initMem = StatisticsLogic.getClearedMem();
         long startTime = System.currentTimeMillis();

         try (LineNumberReader lr = new LineNumberReader(new FileReader(wordsFile))) {
             int totalTermCount = 0;

             // First pass: read all documents and count global term frequencies
             String line = lr.readLine();
             while (line != null) {
                 String[] terms = line.split(",");
                 documentLines.add(terms);

                 // Count terms starting from index 1 (skip document ID at index 0)
                 for (int i = 1; i < terms.length; i++) {
                     totalTermCount++;
                     globalTermFrequency.merge(terms[i], 1, Integer::sum);
                 }
                 line = lr.readLine();
             }

             // Second pass: calculate weights for each term in each document
             for (String[] terms : documentLines) {
                 String documentId = terms[0];
                 int documentLength = terms.length - 1;

                 // Count term frequencies within this document
                 Map<String, Integer> localTermFrequency = new HashMap<>();
                 for (int i = 1; i < terms.length; i++) {
                     localTermFrequency.merge(terms[i], 1, Integer::sum);
                 }

                 // Calculate weights for each term in this document
                 List<WeightEntry> documentWeights = new ArrayList<>();
                 StringBuilder debugInfo = new StringBuilder();

                 for (Map.Entry<String, Integer> entry : localTermFrequency.entrySet()) {
                     String term = entry.getKey();
                     double termFreqInDocument = entry.getValue();
                     double termFreqGlobal = globalTermFrequency.get(term);

                     // Calculate term weight using smoothing
                     double weight = (1 - smoothingFactor) * termFreqInDocument / documentLength
                             + smoothingFactor * termFreqGlobal / totalTermCount;
                     weight = Math.pow(weight, termFreqInDocument);

                     int termId = Integer.parseInt(term);
                     documentWeights.add(new WeightEntry(termId, weight));

                     // Append to debug info
                     if (logger.isDebugEnabled()) {
                         debugInfo.append(term).append(" ").append(weight).append(",");
                     }
                 }

                 // Log debug information if needed
                 if (logger.isDebugEnabled() && debugInfo.length() > 0) {
                     debugInfo.setLength(debugInfo.length() - 1); // Remove trailing comma
                     logger.debug("WordID: {}, Weight: {}", documentId, debugInfo);
                 }

                 // Store the weights
                 weightList.write(new Weight(Integer.parseInt(documentId), (ArrayList<WeightEntry>) documentWeights));
             }
         } catch (Exception e) {
             logger.error("Error while processing weight file: {}", e.getMessage(), e);
         }

         // Record statistics
         long stopTime = System.currentTimeMillis();
         long endMem = StatisticsLogic.getMemUsed();
         StatisticsLogic.weightIndexPeakMemUsed = (endMem - initMem);
         StatisticsLogic.weightIndexMemUsed = (StatisticsLogic.getClearedMem() - initMem);
         StatisticsLogic.weightIndexBuildTime = (stopTime - startTime);

         // Log performance metrics
         logger.info("Weight processing done in: {} ms", StatisticsLogic.weightIndexBuildTime);
         logger.info("Weights peak memory usage: {} Megabytes", (StatisticsLogic.weightIndexPeakMemUsed/1024)/1024);
         logger.info("Weights clean memory usage: {} Megabytes", (StatisticsLogic.weightIndexMemUsed/1024)/1024);
     }


   /**
     * Calculates weights for a collection of textual objects where each object is represented as:
     * <docID, [termID₁, termID₂, ..., termIDₙ]>
     *
     * Input format:
     * - docID: Unique identifier for each document
     * - termIDₙ: Integer IDs representing terms in the document, where duplicates indicate term frequency
     *
     * The weight for each unique term in a document is calculated using a smoothing-based formula:
     *
     * Initial weight calculation:
     *    weight = (1 - λ) * (tf_d/|d|) + λ * (tf_c/|c|)
     *
     * Final weight with frequency boost:
     *    final_weight = weight^tf_d
     *
     * Parameters:
     * - λ (smoothingFactor): Smoothing parameter in range [0,1]
     *                        0 = only local weights, 1 = only global weights
     * - tf_d: Term frequency in current document (local count)
     * - |d|: Document length (total term count in document)
     * - tf_c: Term frequency in collection (global count)
     * - |c|: Collection length (total term count across all documents)
     */
    public static void ComputeTermWeights(HashMap<Integer, ArrayList<Integer>> textualObjects, IStore weightList, double smoothingFactor) {
        // Term Frequency dictionary for the entire collection
        Map<Integer, Integer> globalTermFrequency = new HashMap<>();
        int totalTermCountInCollection = 0;

        long initMem = StatisticsLogic.getClearedMem();
        long startTime = System.currentTimeMillis();

        // First pass: Calculate global term frequencies and total term count
        for (ArrayList<Integer> termsInDoc : textualObjects.values()) {
            for (Integer termId : termsInDoc) {
                globalTermFrequency.merge(termId, 1, Integer::sum);
                totalTermCountInCollection++;
            }
        }

        // Second pass: Calculate weights for each term in each document
        for (Map.Entry<Integer, ArrayList<Integer>> docEntry : textualObjects.entrySet()) {
            Integer docId = docEntry.getKey();
            ArrayList<Integer> termsInDoc = docEntry.getValue();
            int documentLength = termsInDoc.size();

            if (documentLength == 0) {
                logger.warn("Document with ID {} is empty, skipping.", docId);
                continue;
            }

            // Count term frequencies within this document
            Map<Integer, Integer> localTermFrequency = new HashMap<>();
            for (Integer termId : termsInDoc) {
                localTermFrequency.merge(termId, 1, Integer::sum);
            }

            List<WeightEntry> documentWeights = new ArrayList<>();
            StringBuilder debugInfo = new StringBuilder();

            for (Map.Entry<Integer, Integer> termEntry : localTermFrequency.entrySet()) {
                Integer termId = termEntry.getKey();
                double termFreqInDocument = termEntry.getValue();
                double termFreqGlobal = globalTermFrequency.getOrDefault(termId, 0); // Should always exist if term is in a doc

                // Calculate term weight using smoothing
                double weight = (1 - smoothingFactor) * (termFreqInDocument / documentLength)
                        + smoothingFactor * (termFreqGlobal / totalTermCountInCollection);
                weight = Math.pow(weight, termFreqInDocument);

                documentWeights.add(new WeightEntry(termId, weight));

                // Append to debug info
                if (logger.isDebugEnabled()) {
                    debugInfo.append(termId).append(" ").append(weight).append(",");
                }
            }

            // Log debug information if needed
            if (logger.isDebugEnabled() && debugInfo.length() > 0) {
                debugInfo.setLength(debugInfo.length() - 1); // Remove trailing comma
                logger.debug("DocID: {}, Weights: {}", docId, debugInfo);
            }

            // Store the weights
            weightList.write(new Weight(docId, (ArrayList<WeightEntry>) documentWeights));
        }

        // Record statistics
        long stopTime = System.currentTimeMillis();
        long endMem = StatisticsLogic.getMemUsed();
        StatisticsLogic.weightIndexPeakMemUsed = (endMem - initMem);
        StatisticsLogic.weightIndexMemUsed = (StatisticsLogic.getClearedMem() - initMem);
        StatisticsLogic.weightIndexBuildTime = (stopTime - startTime);

        // Log performance metrics
        logger.info("Weight processing from HashMap done in: {} ms", StatisticsLogic.weightIndexBuildTime);
        logger.info("Weights peak memory usage (HashMap input): {} Megabytes", (StatisticsLogic.weightIndexPeakMemUsed / 1024) / 1024);
        logger.info("Weights clean memory usage (HashMap input): {} Megabytes", (StatisticsLogic.weightIndexMemUsed / 1024) / 1024);
    }



}

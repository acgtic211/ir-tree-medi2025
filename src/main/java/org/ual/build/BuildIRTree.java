package org.ual.build;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.documentindex.IDocumentIndex;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtreelegacy.RTree;
import org.ual.spatialindex.spatialindex.NodeData;
import org.ual.spatialindex.spatialindex.Region;
import org.ual.spatialindex.spatialindex.SpatialIndex;
import org.ual.spatialindex.storage.AbstractDocumentStore;
import org.ual.spatialindex.storage.WeightEntry;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.NodeStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;
import org.ual.utils.main.StatisticsLogic;

import java.io.FileReader;
import java.io.IOException;
import java.io.LineNumberReader;
import java.util.ArrayList;

public class BuildIRTree {
    private static final Logger logger = LogManager.getLogger(BuildIRTree.class);

    /**
     * Build an IR-Tree based on a R-tree and a document store with the term weights
     * @param tree
     * @param dms
     * @return inverted list
     */
    public static void buildTreeIR(RTree tree, AbstractDocumentStore dms, IDocumentIndex invertedFile) {
        // In memory inverted file
        //ArrayListInvertedFileIndex invertedFile = new ArrayListInvertedFileIndex();

        // Start the timers
        long initMem = StatisticsLogic.getClearedMem();
        long startTime = System.currentTimeMillis();
        StatisticsLogic.startMemoryMonitoring();//Start monitoring

        // Build the inverted file
        ArrayList<WeightEntry> invertedIndex = tree.ir(dms, invertedFile);

        // Stop the timers
        long endTime = System.currentTimeMillis();
        //long endMem = StatisticsLogic.getMemUsed();
        StatisticsLogic.stopMemoryMonitoring(); //Stop monitoring

        //StatisticsLogic.irTreePeakMemUsed = (endMem - initMem);
        StatisticsLogic.irTreePeakMemUsed = (StatisticsLogic.getMaxMemoryUsage() - initMem); // This should be more accureate than the previous line, taking into account the peak memory spkikes triggering gc() calls
        StatisticsLogic.irTreeMemUsed = StatisticsLogic.getClearedMem() - initMem;
        StatisticsLogic.irTreeJVMPeakMemUsed = StatisticsLogic.getMaxMemoryUsage();
        StatisticsLogic.irTreeBuildTime = (endTime - startTime);

        logger.info("IRtree build in: {} ms", StatisticsLogic.irTreeBuildTime);
        logger.info("IRtree memory usage: {} Megabytes", (StatisticsLogic.irTreeMemUsed/1024)/1024);
        logger.info("IRtree peak memory usage: {} Megabytes", (StatisticsLogic.irTreePeakMemUsed/1024)/1024);
        logger.info("IRtree JVM peak memory usage: {} Megabytes", (StatisticsLogic.irTreeJVMPeakMemUsed/1024)/1024);

        boolean ret = tree.isIndexValid();
        if (!ret)
            logger.error("Structure is INVALID!");

    }

    // TODO TEST METHOD DELETE
    public static org.ual.spatiotextualindex.irtree.IRTreeNEW buildTreeIRNEW(DatasetParameters datasetParameters, int fanout, double fillFactor, int dimension, AbstractDocumentStore dms, IDocumentIndex invertedFile) {
        // LOAD THE DATASET
        // Create the R-tree
        org.ual.spatiotextualindex.irtree.IRTreeNEW irTreeNEW;
        try (LineNumberReader locationReader = new LineNumberReader((new FileReader(datasetParameters.locationFile)))) {
            // Create a memory based storage manager.
            IStorageManager storageManager = new NodeStorageManager();

            // Create a new, empty, RTree with dimensionality 2, minimum load 70%
            PropertySet propertySet = new PropertySet();

            propertySet.setProperty("FillFactor", fillFactor);

            int capacity = fanout;
            propertySet.setProperty("IndexCapacity", capacity);
            propertySet.setProperty("LeafCapacity", capacity);
            // Index capacity and leaf capacity may be different.

            propertySet.setProperty("Dimension", dimension);
            propertySet.setProperty("TreeVariant", SpatialIndex.RtreeVariantRstar);

            irTreeNEW = new org.ual.spatiotextualindex.irtree.IRTreeNEW(propertySet, storageManager, datasetParameters);

            int count = 0;
            int id;
            double x1, y1;
            double[] f1 = new double[2];
            double[] f2 = new double[2];
            String line;
            String[] temp;

            StatisticsLogic.startMemoryMonitoring();
            long initMem = StatisticsLogic.getClearedMem();
            long startTime = System.currentTimeMillis();

            long lastCallTime = System.currentTimeMillis();
            long maxTimeBetweenCalls = 0;

            while ((line = locationReader.readLine()) != null) {
                temp = line.split(",");
                id = Integer.parseInt(temp[0]);
                x1 = Double.parseDouble(temp[1]);
                y1 = Double.parseDouble(temp[2]);

                f1[0] = x1;
                f1[1] = y1;
                f2[0] = x1;
                f2[1] = y1;
                Region region = new Region(f1, f2);

                long currentCallTime = System.currentTimeMillis();
                long timeBetweenCalls = currentCallTime - lastCallTime;
                maxTimeBetweenCalls = Math.max(maxTimeBetweenCalls, timeBetweenCalls);
                lastCallTime = currentCallTime;

                irTreeNEW.insertData(null, region, id);

                //            if ((count % 1000) == 0)
                //                logger.debug("Count: {}", count);

                count++;
            }

            long endTime = System.currentTimeMillis();
            long endMem = StatisticsLogic.getMemUsed();
            StatisticsLogic.stopMemoryMonitoring(); //Stop monitoring

            logger.info("Maximum time between calls: {} ms", maxTimeBetweenCalls);

            //StatisticsLogic.rTreePeakMemUsed = endMem - initMem;
            StatisticsLogic.rTreePeakMemUsed = (StatisticsLogic.getMaxMemoryUsage() - initMem); // This should be more accureate than the previous line, taking into account the peak memory spkikes triggering gc() calls
            StatisticsLogic.rTreeMemUsed = StatisticsLogic.getClearedMem() - initMem;
            StatisticsLogic.rTreeJVMPeakMemUsed = StatisticsLogic.getMaxMemoryUsage();
            StatisticsLogic.rTreeBuildTime = (endTime - startTime);

            logger.info("[NEW]Operations: {}", count);
            logger.info("[NEW]Tree: {}", irTreeNEW);
            //logger.info("Time: {} minutes", ((end - start) / 1000.0f) / 60.0f);
            logger.info("[NEW]Rtree (R*) build time: {} ms", StatisticsLogic.rTreeBuildTime);
            logger.info("[NEW]Rtree (R*) memory usage: {} Megabytes", (StatisticsLogic.rTreeMemUsed / 1024) / 1024);
            logger.info("[NEW]Rtree (R*) peak memory usage: {} Megabytes", (StatisticsLogic.rTreePeakMemUsed / 1024) / 1024);
            logger.info("[NEW]Rtree (R*) JVM peak memory usage: {} Megabytes", (StatisticsLogic.rTreeJVMPeakMemUsed / 1024) / 1024);


            // since we created a new RTree, the PropertySet that was used to initialize the structure
            // now contains the IndexIdentifier property, which can be used later to reuse the index.
            // (Remember that multiple indices may reside in the same storage manager at the same time
            // and every one is accessed using its unique IndexIdentifier).
            Integer indexID = (Integer) propertySet.getProperty("IndexIdentifier");
            logger.debug("Index ID: {}", indexID);

            boolean ret = irTreeNEW.isIndexValid();
            if (!ret)
                logger.error("Structure is INVALID!");

            //return irTreeNEW;
        } catch (IOException e) {
            logger.error("Fail to operate with file: ", e);
            throw new RuntimeException(e);
        }


        // In memory inverted file
        //ArrayListInvertedFileIndex invertedFile = new ArrayListInvertedFileIndex();

        // Start the timers
        long initMem = StatisticsLogic.getClearedMem();
        long startTime = System.currentTimeMillis();
        StatisticsLogic.startMemoryMonitoring();//Start monitoring

        // Build the inverted file
        ArrayList<WeightEntry> invertedIndex = irTreeNEW.createIRTree(dms, invertedFile);

        // Stop the timers
        long endTime = System.currentTimeMillis();
        //long endMem = StatisticsLogic.getMemUsed();
        StatisticsLogic.stopMemoryMonitoring(); //Stop monitoring

        //StatisticsLogic.irTreePeakMemUsed = (endMem - initMem);
        StatisticsLogic.irTreePeakMemUsed = (StatisticsLogic.getMaxMemoryUsage() - initMem); // This should be more accureate than the previous line, taking into account the peak memory spkikes triggering gc() calls
        StatisticsLogic.irTreeMemUsed = StatisticsLogic.getClearedMem() - initMem;
        StatisticsLogic.irTreeJVMPeakMemUsed = StatisticsLogic.getMaxMemoryUsage();
        StatisticsLogic.irTreeBuildTime = (endTime - startTime);

        logger.info("IRtree build in: {} ms", StatisticsLogic.irTreeBuildTime);
        logger.info("IRtree memory usage: {} Megabytes", (StatisticsLogic.irTreeMemUsed / 1024) / 1024);
        logger.info("IRtree peak memory usage: {} Megabytes", (StatisticsLogic.irTreePeakMemUsed / 1024) / 1024);
        logger.info("IRtree JVM peak memory usage: {} Megabytes", (StatisticsLogic.irTreeJVMPeakMemUsed / 1024) / 1024);

        boolean ret = irTreeNEW.isIndexValid();
        if (!ret)
            logger.error("Structure is INVALID!");

        return irTreeNEW;
    }


    // TODO TEST METHOD DELETE
    public static org.ual.spatiotextualindex.irtree.IRTreeNEW buildTreeIRSTRNEW(DatasetParameters datasetParameters, int fanout, double fillFactor, int dimension, AbstractDocumentStore dms, IDocumentIndex invertedFile) {
        // LOAD THE DATASET
        // Create the R-tree
        org.ual.spatiotextualindex.irtree.IRTreeNEW irTreeNEW;
        try (LineNumberReader locationReader = new LineNumberReader((new FileReader(datasetParameters.locationFile)))) {
            // Create a memory based storage manager.
            IStorageManager storageManager = new NodeStorageManager();

            // Create a new, empty, RTree with dimensionality 2, minimum load 70%
            PropertySet propertySet = new PropertySet();

            propertySet.setProperty("FillFactor", fillFactor);

            int capacity = fanout;
            propertySet.setProperty("IndexCapacity", capacity);
            propertySet.setProperty("LeafCapacity", capacity);
            // Index capacity and leaf capacity may be different.

            propertySet.setProperty("Dimension", dimension);
            propertySet.setProperty("TreeVariant", SpatialIndex.RtreeVariantRstar);

            irTreeNEW = new org.ual.spatiotextualindex.irtree.IRTreeNEW(propertySet, storageManager, datasetParameters);

            int count = 0;
            int id;
            double x1, y1;
            double[] f1 = new double[2];
            double[] f2 = new double[2];
            String line;
            String[] temp;

            StatisticsLogic.startMemoryMonitoring();
            long initMem = StatisticsLogic.getClearedMem();
            long startTime = System.currentTimeMillis();

            long lastCallTime = System.currentTimeMillis();
            long maxTimeBetweenCalls = 0;

            while ((line = locationReader.readLine()) != null) {
                temp = line.split(",");
                id = Integer.parseInt(temp[0]);
                x1 = Double.parseDouble(temp[1]);
                y1 = Double.parseDouble(temp[2]);

                f1[0] = x1;
                f1[1] = y1;
                f2[0] = x1;
                f2[1] = y1;
                Region region = new Region(f1, f2);

                long currentCallTime = System.currentTimeMillis();
                long timeBetweenCalls = currentCallTime - lastCallTime;
                maxTimeBetweenCalls = Math.max(maxTimeBetweenCalls, timeBetweenCalls);
                lastCallTime = currentCallTime;

                //irTreeNEW.insertData(null, region, id);

                irTreeNEW.storePseudoNodes(new NodeData(0), region, id);

                count++;
            }

            logger.info("Processing pseudo nodes");
            irTreeNEW.bulkLoadRTree(org.ual.spatialindex.rtree.RTree.BulkLoadMethod.BLM_STR);

            // TODO CHECK if this should be here or in the RTREE
            // Clear pseudo nodes
            irTreeNEW.pseudoNodes.clear();

            long endTime = System.currentTimeMillis();
            long endMem = StatisticsLogic.getMemUsed();
            StatisticsLogic.stopMemoryMonitoring(); //Stop monitoring

            logger.info("Maximum time between calls: {} ms", maxTimeBetweenCalls);

            //StatisticsLogic.rTreePeakMemUsed = endMem - initMem;
            StatisticsLogic.rTreePeakMemUsed = (StatisticsLogic.getMaxMemoryUsage() - initMem); // This should be more accureate than the previous line, taking into account the peak memory spkikes triggering gc() calls
            StatisticsLogic.rTreeMemUsed = StatisticsLogic.getClearedMem() - initMem;
            StatisticsLogic.rTreeJVMPeakMemUsed = StatisticsLogic.getMaxMemoryUsage();
            StatisticsLogic.rTreeBuildTime = (endTime - startTime);

            logger.info("[NEW]Operations: {}", count);
            logger.info("[NEW]Tree: {}", irTreeNEW);
            //logger.info("Time: {} minutes", ((end - start) / 1000.0f) / 60.0f);
            logger.info("[NEW]Rtree (STR) build time: {} ms", StatisticsLogic.rTreeBuildTime);
            logger.info("[NEW]Rtree (STR) memory usage: {} Megabytes", (StatisticsLogic.rTreeMemUsed / 1024) / 1024);
            logger.info("[NEW]Rtree (STR) peak memory usage: {} Megabytes", (StatisticsLogic.rTreePeakMemUsed / 1024) / 1024);
            logger.info("[NEW]Rtree (STR) JVM peak memory usage: {} Megabytes", (StatisticsLogic.rTreeJVMPeakMemUsed / 1024) / 1024);


            // since we created a new RTree, the PropertySet that was used to initialize the structure
            // now contains the IndexIdentifier property, which can be used later to reuse the index.
            // (Remember that multiple indices may reside in the same storage manager at the same time
            // and every one is accessed using its unique IndexIdentifier).
            Integer indexID = (Integer) propertySet.getProperty("IndexIdentifier");
            logger.debug("Index ID: {}", indexID);

            boolean ret = irTreeNEW.isIndexValid();
            if (!ret)
                logger.error("Structure is INVALID!");

            //return irTreeNEW;
        } catch (IOException e) {
            logger.error("Fail to operate with file: ", e);
            throw new RuntimeException(e);
        }


        // In memory inverted file
        //ArrayListInvertedFileIndex invertedFile = new ArrayListInvertedFileIndex();

        // Start the timers
        long initMem = StatisticsLogic.getClearedMem();
        long startTime = System.currentTimeMillis();
        StatisticsLogic.startMemoryMonitoring();//Start monitoring

        // Build the inverted file
        ArrayList<WeightEntry> invertedIndex = irTreeNEW.createIRTree(dms, invertedFile);

        // Stop the timers
        long endTime = System.currentTimeMillis();
        //long endMem = StatisticsLogic.getMemUsed();
        StatisticsLogic.stopMemoryMonitoring(); //Stop monitoring

        //StatisticsLogic.irTreePeakMemUsed = (endMem - initMem);
        StatisticsLogic.irTreePeakMemUsed = (StatisticsLogic.getMaxMemoryUsage() - initMem); // This should be more accureate than the previous line, taking into account the peak memory spkikes triggering gc() calls
        StatisticsLogic.irTreeMemUsed = StatisticsLogic.getClearedMem() - initMem;
        StatisticsLogic.irTreeJVMPeakMemUsed = StatisticsLogic.getMaxMemoryUsage();
        StatisticsLogic.irTreeBuildTime = (endTime - startTime);

        logger.info("IRtree build in: {} ms", StatisticsLogic.irTreeBuildTime);
        logger.info("IRtree memory usage: {} Megabytes", (StatisticsLogic.irTreeMemUsed / 1024) / 1024);
        logger.info("IRtree peak memory usage: {} Megabytes", (StatisticsLogic.irTreePeakMemUsed / 1024) / 1024);
        logger.info("IRtree JVM peak memory usage: {} Megabytes", (StatisticsLogic.irTreeJVMPeakMemUsed / 1024) / 1024);

        boolean ret = irTreeNEW.isIndexValid();
        if (!ret)
            logger.error("Structure is INVALID!");

        return irTreeNEW;
    }


    // TODO DELETE THIS FUNCTION
//    @Deprecated
//    public static HashMapInvertedFileIndex buildTreeIRWithNEWInvFile(RTree tree, AbstractDocumentStore dms) {
//        // In memory inverted file
//        HashMapInvertedFileIndex invertedFile = new HashMapInvertedFileIndex();
//
//        // Start the timers
//        long initMem = StatisticsLogic.getClearedMem();
//        long startTime = System.currentTimeMillis();
//        StatisticsLogic.startMemoryMonitoring();//Start monitoring
//
//        // Build the inverted file
//        ArrayList<WeightEntry> invertedIndex = tree.ir(dms, invertedFile);
//
//        // Stop the timers
//        long endTime = System.currentTimeMillis();
//        //long endMem = StatisticsLogic.getMemUsed();
//        StatisticsLogic.stopMemoryMonitoring(); //Stop monitoring
//
//        //StatisticsLogic.irTreePeakMemUsed = (endMem - initMem);
//        StatisticsLogic.irTreePeakMemUsed = (StatisticsLogic.getMaxMemoryUsage() - initMem); // This should be more accureate than the previous line, taking into account the peak memory spkikes triggering gc() calls
//        StatisticsLogic.irTreeMemUsed = StatisticsLogic.getClearedMem() - initMem;
//        StatisticsLogic.irTreeJVMPeakMemUsed = StatisticsLogic.getMaxMemoryUsage();
//        StatisticsLogic.irTreeBuildTime = (endTime - startTime);
//
//        logger.info("IRtree build in: {} ms", StatisticsLogic.irTreeBuildTime);
//        logger.info("IRtree memory usage: {} Megabytes", (StatisticsLogic.irTreeMemUsed/1024)/1024);
//        logger.info("IRtree peak memory usage: {} Megabytes", (StatisticsLogic.irTreePeakMemUsed/1024)/1024);
//        logger.info("IRtree JVM peak memory usage: {} Megabytes", (StatisticsLogic.irTreeJVMPeakMemUsed/1024)/1024);
//
//        boolean ret = tree.isIndexValid();
//        if (!ret)
//            logger.error("Structure is INVALID!");
//
//        return invertedFile;
//    }
}

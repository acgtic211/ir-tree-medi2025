package org.ual.spatialindex.spatialindex;

import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;

public class SpatialIndex {
    public static final String EMAIL = "marioh@cs.ucr.edu";
    public static final String VERSION = "0.44.2b";
    public static final String DATE = "27 July 2003";

    public static final double EPSILON = 1.192092896e-07;

    public static final int RtreeVariantQuadratic = 1;
    public static final int RtreeVariantLinear = 2;
    public static final int RtreeVariantRstar = 3;

    public static final int PersistentIndex = 1;
    public static final int PersistentLeaf = 2;

    public static final int ContainmentQuery = 1;
    public static final int IntersectionQuery = 2;


    public static String getTreeVariantString(int variant) {
        switch (variant) {
            case RtreeVariantQuadratic:
                return "RTreeVariantQuadratic";
            case RtreeVariantLinear:
                return "RTreeVariantLinear";
            case RtreeVariantRstar:
                return "RTreeVariantRstar";
            default:
                return "Unknown variant";
        }
    }

//    public enum RTreeVariant {
//        QUADRATIC(1),
//        LINEAR(2),
//        RSTAR(3);
//
//        private final int value;
//
//        RTreeVariant(int value) {
//            this.value = value;
//        }
//
//        public int getValue() {
//            return value;
//        }
//    }

    public enum PersistentType {
        INDEX(1),
        LEAF(2);

        private final int value;

        PersistentType(int value) {
            this.value = value;
        }

        public int getValue() {
            return value;
        }
    }

    public enum QueryType {
        CONTAINMENT(1),
        INTERSECTION(2);

        private final int value;

        QueryType(int value) {
            this.value = value;
        }

        public int getValue() {
            return value;
        }
    }


    public static ISpatialIndex createRTree(PropertySet ps, IStorageManager sm)
    {
        return null;
    }

//    public static IStorageManager createMemoryStorageManager(PropertySet ps)
//    {
//        IStorageManager sm = (IStorageManager) new MemoryStorageManager();
//        return sm;
//    }

//    public static IStorageManager createDiskStorageManager(PropertySet ps)
//            throws SecurityException, NullPointerException, IOException, FileNotFoundException, IllegalArgumentException
//    {
//        IStorageManager sm = (IStorageManager) new DiskStorageManager(ps);
//        return sm;
//    }
}

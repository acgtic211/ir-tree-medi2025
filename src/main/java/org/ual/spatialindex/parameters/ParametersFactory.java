package org.ual.spatialindex.parameters;

import org.ual.spatialindex.spatialindex.Point;

public class ParametersFactory {
    public static DatasetParameters getParameters(Dataset dataset) {
        switch (dataset) {
            case PAPER_SET:
                return new DatasetParameters("src/main/resources/data/paper_keywords.txt",
                        "src/main/resources/data/paper_locations.txt",
                        0, 30,
                        0, 27,
                        5,
                        new int[]{2, 1, 3, 5, 4},
                        new Point[]{
                                new Point(new double[]{-4.75, -3.775}),
                                new Point(new double[]{1.25, -3.775}),
                                new Point(new double[]{0.25, -2.875}),
                                new Point(new double[]{3.25, -2.875}),
                                new Point(new double[]{-0.75, 2.075}),
                                new Point(new double[]{2.25, 2.075}),
                                new Point(new double[]{-1.75, 4.775}),
                                new Point(new double[]{4.75, 4.775})
                        });
            case TESTING_SET:
                return new DatasetParameters("src/main/resources/data/key_test.txt",
                        "src/main/resources/data/loc_test.txt",
                        -5, 5,
                        -4, 8,
                        7,
                        new int[]{5, 2, 1, 3, 4, 6, 10},
                        new Point[]{
                                new Point(new double[]{-4.75, -3.7}),
                                new Point(new double[]{1.25, -3.7}),
                                new Point(new double[]{0.25, -3.1}),
                                new Point(new double[]{3.25, -3.1}),
                                new Point(new double[]{-2.75, -0.7}),
                                new Point(new double[]{-0.75, 2.3}),
                                new Point(new double[]{2.25, 2.3}),
                                new Point(new double[]{-1.75, 5.3}),
                                new Point(new double[]{4.75, 5.3}),
                                new Point(new double[]{0.25, 7.7})
                        });
            case ORIGINAL_SET:
                return new DatasetParameters("src/main/resources/data/keywords.txt",
                        "src/main/resources/data/locations.txt",
                        31, 49,
                        -118, -81,
                        6,
                        new int[]{5, 1, 2, 4, 3, 6},
                        new Point[]{
                                new Point(new double[]{-4.75, -3.775}),
                                new Point(new double[]{1.25, -3.775}),
                                new Point(new double[]{0.25, -2.875}),
                                new Point(new double[]{3.25, -2.875}),
                                new Point(new double[]{-0.75, 2.075}),
                                new Point(new double[]{2.25, 2.075}),
                                new Point(new double[]{-1.75, 4.775}),
                                new Point(new double[]{4.75, 4.775})
                        });
            case HOTEL_SET:
                return new DatasetParameters("src/main/resources/data/hotel_doc",
                        "src/main/resources/data/hotel_loc",
                        19, 70,
                        -159, -68,
                        600,
                        new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9},
                        new Point[]{
                                new Point(new double[]{-75.071658, 41.182834}),
                                new Point(new double[]{-116.232766, 33.504148}),
                                new Point(new double[]{-120.806223, 38.623272}),
                                new Point(new double[]{-84.218571, 33.504148}),
                                new Point(new double[]{-79.645114, 36.063710}),
                                new Point(new double[]{-88.792027, 41.182834}),
                                new Point(new double[]{-84.218571, 41.182834}),
                                new Point(new double[]{-84.218571, 38.623272}),
                                new Point(new double[]{-75.071658, 38.623272}),
                                new Point(new double[]{-84.218571, 36.063710})
                        });
            case POSTAL_CODES_SET:
                return new DatasetParameters("src/main/resources/data/postal_doc.txt",
                        "src/main/resources/data/postal_loc.txt",
                        -176, 180,
                        -159, 74,
                        549405,
                        new int[]{1, 8, 6, 872, 892, 890, 878, 882, 881, 898},
                        new Point[]{
                                new Point(new double[]{-175.0, 20.0}),
                                new Point(new double[]{-174.0, 21.0}),
                                new Point(new double[]{-173.0, 22.0}),
                                new Point(new double[]{-172.0, 23.0}),
                                new Point(new double[]{-171.0, 24.0}),
                                new Point(new double[]{-170.0, 25.0}),
                                new Point(new double[]{-169.0, 26.0}),
                                new Point(new double[]{-168.0, 27.0}),
                                new Point(new double[]{-167.0, 28.0}),
                                new Point(new double[]{-166.0, 29.0})
                        });
            case SPORTS_SET:
                return new DatasetParameters("src/main/resources/data/sports_doc.txt",
                        "src/main/resources/data/sports_loc.txt",
                        -180, 180,
                        -90, 79,
                        452950,
                        new int[]{82, 138, 1, 164, 202, 118, 3462, 203, 17, 907},
                        new Point[]{
                                new Point(new double[]{49.147281, 8.933659}),
                                new Point(new double[]{40.716061, 8.933659}),
                                new Point(new double[]{40.716061, -80.973918}),
                                new Point(new double[]{49.147281, -9.047856}),
                                new Point(new double[]{40.716061, -9.047856}),
                                new Point(new double[]{57.578500, 8.933659}),
                                new Point(new double[]{49.147281, 26.915175}),
                                new Point(new double[]{40.716061, -98.955434}),
                                new Point(new double[]{32.284842, -116.936950}),
                                new Point(new double[]{57.578500, 26.915175})
                        });
            case PARKS_SET:
                return new DatasetParameters("src/main/resources/data/parks_doc.txt",
                        "src/main/resources/data/parks_loc.txt",
                        -180, 180,
                        -90, 81,
                        1002722,
                        new int[]{15, 3, 4, 384, 39, 156, 0, 1, 25, 1162},
                        new Point[]{
                                new Point(new double[]{51.080628, 8.910315}),
                                new Point(new double[]{42.532236, 8.910315}),
                                new Point(new double[]{51.080628, 26.870788}),
                                new Point(new double[]{51.080628, -9.050157}),
                                new Point(new double[]{51.080628, 44.831260}),
                                new Point(new double[]{42.532236, -80.892046}),
                                new Point(new double[]{59.629020, 26.870788}),
                                new Point(new double[]{59.629020, 8.910315}),
                                new Point(new double[]{42.532236, 26.870788}),
                                new Point(new double[]{59.629020, 44.831260})
                        });
            default:
                throw new IllegalArgumentException("Unknown dataset: " + dataset);
        }
    }
}

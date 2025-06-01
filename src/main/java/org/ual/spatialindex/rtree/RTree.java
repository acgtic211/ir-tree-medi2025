package org.ual.spatialindex.rtree;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.rtreebase.BaseLeaf;
import org.ual.spatialindex.rtreebase.BaseNode;
import org.ual.spatialindex.rtreebase.BaseRTree;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.spatialindex.*;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.InvalidPageException;
import org.ual.spatialindex.storagemanager.PropertySet;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Stack;
import java.util.function.Predicate;

public class RTree extends BaseRTree {
    private static final Logger logger = LogManager.getLogger(RTree.class);

    // Fallback parameters (default values)
    private static final int DEFAULT_INDEX_CAPACITY = 50;
    private static final int DEFAULT_LEAF_CAPACITY = 50;
    private static final float DEFAULT_FILL_FACTOR = 0.7f;
    private static final float DEFAULT_SPLIT_DISTRIBUTION_FACTOR = 0.4f;
    private static final float DEFAULT_REINSERT_FACTOR = 0.3f;
    private static final int DEFAULT_NEAR_MINIMUM_OVERLAP_FACTOR = 32;
    private static final int DEFAULT_DIMENSION = 2;
    //private static final int DEFAULT_TREE_VARIANT = SpatialIndex.RtreeVariantRstar;
    private static final int DEFAULT_TREE_VARIANT = SpatialIndex.RtreeVariantRstar;
    private static final float DEFAULT_ALPHA_DISTRIBUTION = 0.5f;

    // Bulk loading methods enumeration.
    public enum BulkLoadMethod {
        BLM_STR
    }
    public ArrayList<Data> pseudoNodes =  new ArrayList<>();


    public RTree(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
        super(storageManager, datasetParameters);
        this.rootID = IStorageManager.NewPage;
        this.infiniteRegion = new Region();
        this.stats = new Statistics();

        registerBaseDefaultValues();
        registerSubclassDefaultValues();

        propertySet.setProperty("IndexIdentifier", this.rootID);
        loadParameters(propertySet);
    }


    //====================================================================================
    //=========================== Default values registration ==========================
    //====================================================================================

    // Final method to ensure base class defaults are always registered correctly.
    private final void registerBaseDefaultValues() {
        defaultValues.put("LeafCapacity", DEFAULT_LEAF_CAPACITY);
        defaultValues.put("IndexCapacity", DEFAULT_INDEX_CAPACITY);
        defaultValues.put("Dimension", DEFAULT_DIMENSION);
        defaultValues.put("FillFactor", DEFAULT_FILL_FACTOR);
        defaultValues.put("SplitDistributionFactor", DEFAULT_SPLIT_DISTRIBUTION_FACTOR);
        defaultValues.put("ReinsertFactor", DEFAULT_REINSERT_FACTOR);
        defaultValues.put("NearMinimumOverlapFactor", DEFAULT_NEAR_MINIMUM_OVERLAP_FACTOR);
        defaultValues.put("TreeVariant", DEFAULT_TREE_VARIANT);
        defaultValues.put("AlphaDistribution", DEFAULT_ALPHA_DISTRIBUTION);

        logger.info("Base default values registered. Current defaults map: {}", defaultValues);
    }

    /**
     * Subclasses override this method to add their specific default values
     * to the {@code defaultValues} map. This method is called after
     * base defaults have been registered.
     * Example: defaultValues.put("SubclassSpecificDouble", 123.45);
     * defaultValues.put("SubclassSpecificEnum", MySubEnum.VALUE_A);
     */
    protected void registerSubclassDefaultValues() {
        // Base implementation is empty. Subclasses will provide their registrations.
        logger.warn("No subclass default values registered by BaseClass's implementation.");
    }

    /**
     * Retrieves a default value of the expected type from the internal defaults map.
     * This is a final private helper to ensure consistent and type-safe retrieval.
     */
//    private <T> T getDefaultValueInternal(String key, Class<T> expectedType) {
//        if (defaultValues.containsKey(key)) {
//            Object value = defaultValues.get(key);
//            if (expectedType.isInstance(value)) {
//                return expectedType.cast(value);
//            } else if (value == null && !expectedType.isPrimitive()) { // Allow null for non-primitive types if explicitly set as default
//                return null;
//            } else {
//                String valueTypeName = (value == null) ? "null" : value.getClass().getName();
//                logger.error("Default value type mismatch for key '{}'. Expected: {}, Actual: {}.",
//                        key, expectedType.getName(), valueTypeName);
//                throw new IllegalStateException(
//                        String.format("Default value for key '%s' is of type %s, but expected %s. Check default value registration.",
//                                key, valueTypeName, expectedType.getName()));
//            }
//        }
//        logger.error("No default value defined for key: '{}' of expected type {}.", key, expectedType.getName());
//        throw new IllegalArgumentException(
//                String.format("No default value defined for key: '%s' in the configuration hierarchy.", key));
//    }
    private <T> T getDefaultValueInternal(String key, Class<T> expectedType) {
        if (!defaultValues.containsKey(key)) {
            logger.error("No default value defined for key: '{}' of expected type {}.", key, expectedType.getName());
            throw new IllegalArgumentException(
                    String.format("No default value defined for key: '%s' in the configuration hierarchy.", key));
        }

        Object value = defaultValues.get(key);

        if (value == null) {
            if (!expectedType.isPrimitive() || expectedType == Void.class) { // Void.class check for theoretical null for void type
                return null; // Allow null for non-primitive types if explicitly set as default
            } else {
                logger.error("Default value for key '{}' is null, which is not permissible for primitive type {}.", key, expectedType.getName());
                throw new IllegalStateException(
                        String.format("Default value for key '%s' is null, but expected primitive type %s.", key, expectedType.getName()));
            }
        }

        // Direct type match
        if (expectedType.isInstance(value)) {
            return expectedType.cast(value);
        }

        // --- Flexible Numeric Conversion Logic ---
        if (value instanceof Number) {
            Number numValue = (Number) value;
            if (expectedType == Double.class) {
                logger.warn("Converting default Number '{}' of type {} to Double for key '{}'.",
                        numValue, value.getClass().getSimpleName(), key);
                return expectedType.cast(numValue.doubleValue());
            }
            if (expectedType == Float.class) {
                logger.warn("Converting default Number '{}' of type {} to Float for key '{}'. Potential precision loss if original was Double.",
                        numValue, value.getClass().getSimpleName(), key);
                return expectedType.cast(numValue.floatValue());
            }
            // Add similar blocks for Integer.class, Long.class, Short.class, Byte.class if needed
            // Example for Integer:
            // if (expectedType == Integer.class) {
            //    if (numValue instanceof Double || numValue instanceof Float) { // Check for potential truncation
            //        logger.warn("Converting floating-point default Number '{}' of type {} to Integer for key '{}'. Truncation will occur.",
            //                     numValue, value.getClass().getSimpleName(), key);
            //    } else {
            //        logger.debug("Converting default Number '{}' of type {} to Integer for key '{}'.",
            //                     numValue, value.getClass().getSimpleName(), key);
            //    }
            //    return expectedType.cast(numValue.intValue());
            // }
        }
        // --- End Flexible Numeric Conversion Logic ---


        // If no direct match and no conversion path was taken:
        String valueTypeName = value.getClass().getName();
        logger.error("Default value type mismatch for key '{}'. Expected: {}, Actual: {}. No automatic conversion applied.",
                key, expectedType.getName(), valueTypeName);
        throw new IllegalStateException(
                String.format("Default value for key '%s' is of type %s, but expected %s. Check default value registration or ensure appropriate conversion logic exists.",
                        key, valueTypeName, expectedType.getName()));
    }

    // --- Integer Property ---
    protected int getIntegerProperty(PropertySet propertySet, String key, Predicate<Integer> validator, String errorMessage) {
        Object var = propertySet.getProperty(key);
        if (var != null) {
            if (var instanceof Integer) {
                int value = (Integer) var;
                if (validator.test(value)) {
                    return value;
                }
                throw new IllegalArgumentException(String.format("%s (Invalid value from PropertySet: %d for key '%s')", errorMessage, value, key));
            } else {
                logger.warn("Property '{}' in PropertySet is of type {} with value '{}' but expected Integer. Using default.", key, var.getClass().getName(), var);
            }
        }

        int defaultValue = getDefaultValueInternal(key, Integer.class);
        logger.warn("Property '{}' not found in PropertySet or incompatible type. Using default value. {}", key, defaultValue);
        if (validator.test(defaultValue)) {
            return defaultValue;
        }
        throw new IllegalStateException(String.format("Default value for key '%s' (%d) failed validation: %s", key, defaultValue, errorMessage));
    }

    // --- Double Property ---
    protected double getDoubleProperty(PropertySet propertySet, String key, Predicate<Double> validator, String errorMessage) {
        Object var = propertySet.getProperty(key);
        if (var != null) {
            if (var instanceof Double) {
                double value = (Double) var;
                if (validator.test(value)) {
                    return value;
                }
                throw new IllegalArgumentException(String.format("%s (Invalid value from PropertySet: %f for key '%s')", errorMessage, value, key));
            } else if (var instanceof Number) { // Handle if it's an Integer that can be a Double
                double value = ((Number) var).doubleValue();
                if (validator.test(value)) {
                    return value;
                }
                throw new IllegalArgumentException(String.format("%s (Invalid value (converted from Number) from PropertySet: %f for key '%s')", errorMessage, value, key));
            }
            else {
                logger.warn("Property '{}' in PropertySet is of type {} but expected Double or Number. Using default.", key, var.getClass().getName());
            }
        }

        double defaultValue = getDefaultValueInternal(key, Double.class);
        logger.warn("Property '{}' not found in PropertySet or incompatible type. Using default value.", defaultValue);
        if (validator.test(defaultValue)) {
            return defaultValue;
        }
        throw new IllegalStateException(String.format("Default value for key '%s' (%f) failed validation: %s", key, defaultValue, errorMessage));
    }

    protected float getFloatProperty(PropertySet propertySet, String key, Predicate<Float> validator, String errorMessage) {
        Object var = propertySet.getProperty(key);
        if (var != null) {
            if (var instanceof Float) {
                float value = (Float) var;
                if (validator.test(value)) {
                    return value;
                }
                throw new IllegalArgumentException(String.format("%s (Invalid value from PropertySet: %f for key '%s')", errorMessage, value, key));
            } else if (var instanceof Number) { // Handle Double, Integer etc. from PropertySet and convert to float
                Number numVar = (Number) var;
                float value = numVar.floatValue();
                // Log if there might be precision loss, e.g., if numVar was a Double with more precision
                if (numVar instanceof Double && ((Double)numVar).doubleValue() != (double)value) {
                    logger.warn("Property '{}' in PropertySet (a Double: {}) was converted to Float: {}. Potential precision loss.", key, numVar, value);
                } else {
                    logger.warn("Property '{}' in PropertySet is of type {}, converting to Float: {}.", key, var.getClass().getName(), value);
                }

                if (validator.test(value)) {
                    return value;
                }
                throw new IllegalArgumentException(String.format("%s (Invalid value (converted from Number %s) from PropertySet: %f for key '%s')", errorMessage, var.getClass().getSimpleName(), value, key));
            } else {
                logger.warn("Property '{}' in PropertySet is of type {} but expected Float or Number. Using default.", key, var.getClass().getName());
            }
        }

        float defaultValue = getDefaultValueInternal(key, Float.class);
        logger.warn("Property '{}' not found in PropertySet or incompatible type. Using default value for key '{}'.", key, defaultValue);
        if (validator.test(defaultValue)) {
            return defaultValue;
        }
        throw new IllegalStateException(String.format("Default value for key '%s' (%f) failed validation: %s", key, defaultValue, errorMessage));
    }

    // --- Enum Property ---
    @SuppressWarnings("unchecked") // For casting to E after type checks
    protected <E extends Enum<E>> E getEnumProperty(PropertySet propertySet, String key, Class<E> enumClass, Predicate<E> validator, String errorMessage) {
        Object var = propertySet.getProperty(key);
        E valueToValidate = null;

        if (var != null) {
            if (enumClass.isInstance(var)) {
                valueToValidate = enumClass.cast(var);
            } else if (var instanceof String) {
                try {
                    valueToValidate = Enum.valueOf(enumClass, (String) var);
                } catch (IllegalArgumentException e) {
                    logger.warn("Property '{}' in PropertySet is a String '{}' which is not a valid constant for enum {}. Using default.", key, var, enumClass.getSimpleName());
                }
            } else {
                logger.warn("Property '{}' in PropertySet is of type {} but expected {} or String. Using default.", key, var.getClass().getName(), enumClass.getSimpleName());
            }

            if (valueToValidate != null) {
                if (validator.test(valueToValidate)) {
                    return valueToValidate;
                }
                throw new IllegalArgumentException(String.format("%s (Invalid value from PropertySet: %s for key '%s')", errorMessage, valueToValidate.name(), key));
            }
        }

        logger.warn("Property '{}' not found, incompatible, or failed conversion in PropertySet for enum {}. Using default.", key, enumClass.getSimpleName());
        E defaultValue = getDefaultValueInternal(key, enumClass);
        if (validator.test(defaultValue)) {
            return defaultValue;
        }
        throw new IllegalStateException(String.format("Default value for key '%s' (%s) for enum %s failed validation: %s", key, defaultValue.name(), enumClass.getSimpleName(), errorMessage));
    }







    //==========================================================================================
    //=========================== Parameter loading and validation ==========================
    //==========================================================================================


    /**
      * Loads and validates configuration parameters for the RTree from the provided property set.
      * These parameters include tree variant, capacities, dimensions, and various factors that
      * control the tree's behavior. If a property is missing or invalid, falls back to default values.
      *
      * @param propertySet The property set containing RTree configuration parameters
      * @throws IllegalArgumentException if a required property value is invalid
      */
    @Override
    protected void loadParameters(PropertySet propertySet) {
        // Load integer properties with validation
        treeVariant = getIntegerProperty(propertySet, "TreeVariant", i ->
            i == SpatialIndex.RtreeVariantLinear ||
            i == SpatialIndex.RtreeVariantQuadratic ||
            i == SpatialIndex.RtreeVariantRstar,
            "Property TreeVariant not a valid variant");

        indexCapacity = getIntegerProperty(propertySet, "IndexCapacity", i -> i >= 3,
            "Property IndexCapacity must be >= 3");

        leafCapacity = getIntegerProperty(propertySet, "LeafCapacity", i -> i >= 3,
            "Property LeafCapacity must be >= 3");

        nearMinimumOverlapFactor = getIntegerProperty(propertySet, "NearMinimumOverlapFactor", i ->
            i >= 1 && i <= indexCapacity && i <= leafCapacity,
            "Property NearMinimumOverlapFactor must be less than both index and leaf capacities");

        dimension = getIntegerProperty(propertySet, "Dimension", i -> i > 1,
            "Property Dimension must be >= 1");

        // Load float properties with validation
        fillFactor = getFloatProperty(propertySet, "FillFactor", f -> f > 0.0 && f < 1.0,
            "Property FillFactor must be in (0.0, 1.0)");

        splitDistributionFactor = getFloatProperty(propertySet, "SplitDistributionFactor", f -> f > 0.0 && f < 1.0,
            "Property SplitDistributionFactor must be in (0.0, 1.0)");

        reinsertFactor = getFloatProperty(propertySet, "ReinsertFactor", f -> f > 0.0f && f < 1.0f,
            "Property ReinsertFactor must be in (0.0, 1.0)");

        alphaDistribution = getFloatProperty(propertySet, "AlphaDistribution", f -> f >= 0.0f && f <= 1.0f,
            "Property AlphaDistribution must be in [0.0, 1.0]");

        initializeInfiniteRegion();
        initializeRootNode();
    }

    /**
      * Initializes the infinite region for the RTree.
      * The infinite region represents an unbounded space in the coordinate system,
      * where each dimension extends from positive to negative infinity.
      * This is achieved by setting each dimension's lower bound to positive infinity
      * and upper bound to negative infinity, creating an invalid region that serves
      * as a special marker.
      *
      * @see Region
      */
    private void initializeInfiniteRegion() {
        infiniteRegion.low = new double[dimension];
        infiniteRegion.high = new double[dimension];
        for (int dim = 0; dim < dimension; dim++) {
            infiniteRegion.low[dim] = Double.POSITIVE_INFINITY;
            infiniteRegion.high[dim] = Double.NEGATIVE_INFINITY;
        }
    }

    /**
      * Initializes the root node of the RTree.
      * The root node is created as a new BaseLeaf instance,
      * and its identifier is stored in the rootID variable.
      * The tree height is set to 1, indicating that the tree
      * currently consists of only the root node.
      */
    private void initializeRootNode() {
        stats.setTreeHeight(1);
        stats.addNodeInLevel(0);
        BaseLeaf root = new BaseLeaf(this, -1);
        rootID = writeNode(root);
    }

    /**
      * Retrieves an integer property from the property set, validates it using the provided predicate,
      * and returns its value. If the property is not found or invalid, falls back to a default value.
      *
      * @param propertySet The property set containing the properties
      * @param key The key of the property to retrieve
      * @param validator A predicate to validate the property value
      * @param errorMessage The error message to throw if validation fails
      * @return The validated integer property value
      */
//    protected int getIntegerProperty(PropertySet propertySet, String key, Predicate<Integer> validator, String errorMessage) {
//        Object var = propertySet.getProperty(key);
//        if (var instanceof Integer) {
//            int value = (Integer) var;
//            if (validator.test(value)) {
//                return value;
//            }
//            throw new IllegalArgumentException(errorMessage);
//        }
//
//        logger.warn("Property '{}' not found or invalid. Using default value.", key);
//        return getDefaultIntegerValue(key);
//    }

    /**
      * Retrieves a double property from the property set, validates it using the provided predicate,
      * and returns its value. If the property is not found or invalid, falls back to a default value.
      *
      * @param propertySet The property set containing the properties
      * @param key The key of the property to retrieve
      * @param validator A predicate to validate the property value
      * @param errorMessage The error message to throw if validation fails
      * @return The validated double property value
      */
//    protected double getDoubleProperty(PropertySet propertySet, String key, Predicate<Double> validator, String errorMessage) {
//        Object var = propertySet.getProperty(key);
//        if (var instanceof Double) {
//            double value = (Double) var;
//            if (validator.test(value)) {
//                return value;
//            }
//            throw new IllegalArgumentException(errorMessage);
//        }
//
//        logger.warn("Property '{}' not found or invalid. Using default value.", key);
//        return getDefaultDoubleValue(key);
//    }

    /**
      * Retrieves the default value for a given key.
      * This method is used to provide fallback values for properties
      * that are not found in the property set or are invalid.
      *
      * @param key The key of the property
      * @return The default value for the specified key
      */
//    private int getDefaultIntegerValue(String key) {
//        switch (key) {
//            case "TreeVariant": return DEFAULT_TREE_VARIANT;
//            case "IndexCapacity": return DEFAULT_INDEX_CAPACITY;
//            case "LeafCapacity": return DEFAULT_LEAF_CAPACITY;
//            case "NearMinimumOverlapFactor": return DEFAULT_NEAR_MINIMUM_OVERLAP_FACTOR;
//            case "Dimension": return DEFAULT_DIMENSION;
//            default: throw new IllegalArgumentException("No default value defined for key: " + key);
//        }
//    }

    /**
      * Retrieves the default value for a given key.
      * This method is used to provide fallback values for properties
      * that are not found in the property set or are invalid.
      *
      * @param key The key of the property
      * @return The default value for the specified key
      */
//    private double getDefaultDoubleValue(String key) {
//        switch (key) {
//            case "FillFactor": return DEFAULT_FILL_FACTOR;
//            case "SplitDistributionFactor": return DEFAULT_SPLIT_DISTRIBUTION_FACTOR;
//            case "ReinsertFactor": return DEFAULT_REINSERT_FACTOR;
//            default: throw new IllegalArgumentException("No default value defined for key: " + key);
//        }
//    }


    //==========================
    // ISpatialIndex interface
    //===========================

    /**
       * Inserts data with document references into the RTree.
       * This method is currently not supported - use {@link #insertData(NodeData, IShape, int)} instead.
       *
       * @param data  The node data to be inserted, containing the payload information
       * @param shape The spatial shape representing the object's geometry
       * @param id    The unique identifier for the data entry
       * @param doc   A set of document IDs associated with the data entry
       * @throws UnsupportedOperationException This method is not implemented - use
       *         {@link #insertData(NodeData, IShape, int)} for data insertion
       * @see #insertData(NodeData, IShape, int) The supported insertion method
       */
    @Override
    public void insertData(NodeData data, final IShape shape, int id, HashSet<Integer> doc) {
        throw new UnsupportedOperationException("This method is not supported. Use insertData without document parameter instead.");
    }

    protected void insertDataImpl(NodeData datum, Region region, int id, HashSet<Integer> doc) {
        throw new UnsupportedOperationException("This method is not supported. Use the version without document parameter instead.");
    }


    /**
      * Inserts data into the RTree with spatial indexing.
      * This method serves as the main entry point for data insertion operations.
      * It performs the following steps:
      * 1. Validates the input shape's dimension against the tree's dimension
      * 2. Extracts the minimum bounding rectangle (MBR) from the shape
      * 3. Delegates to insertDataImpl for the actual insertion process
      *
      * @param data  The node data to be inserted, containing the payload information
      *             that will be stored in the tree node
      * @param shape The spatial shape representing the object's geometry. Must have
      *             the same dimension as the RTree's configured dimension
      * @param id    The unique identifier for the data entry. Used to reference
      *             the object within the tree structure
      * @throws IllegalArgumentException if the shape's dimension does not match
      *         the tree's configured dimension
      * @throws NullPointerException if either data or shape parameters are null
      * @see #insertDataImpl(NodeData, Region, int)
      */
    @Override
    public void insertData(final NodeData data, final IShape shape, int id) {
        // Validate dimension early to fail fast
        if (shape.getDimension() != dimension) {
            throw new IllegalArgumentException("insertData: Shape has the wrong number of dimensions.");
        }

        // Extract MBR once and reuse
        Region mbr = shape.getMBR();

        // Delegate to implementation method
        insertDataImpl(data, mbr, id);
    }


    /**
       * Implementation of data insertion into the RTree.
       * This method handles the actual insertion process by:
       * 1. Creating a path buffer to track the insertion path
       * 2. Reading the root node
       * 3. Finding the appropriate leaf node
       * 4. Performing the insertion
       * 5. Updating tree statistics
       *
       * @param data The node data to be inserted into the tree
       * @param mbr  The minimum bounding rectangle of the data being inserted.
       *            Must have the same dimension as the tree
       * @param id   The unique identifier for the data entry
       * @throws IllegalArgumentException if the mbr's dimension doesn't match
       *         the tree's configured dimension
       * @throws InvalidPageException if there's an error reading the root node
       */
    protected void insertDataImpl(NodeData data, Region mbr, int id) {
        assert mbr.getDimension() == dimension;

        // Create path buffer to track insertion path
        Stack<Integer> pathBuffer = new Stack<>();

        // Read the root node
        BaseNode root = readNode(rootID);

        // Initialize overflow table based on tree height
        boolean[] overflowTable = new boolean[root.getLevel()];
        // No need to explicitly set to false as boolean arrays are initialized with false values

        // Find the appropriate leaf node for insertion
        BaseNode leaf = root.chooseSubtree(mbr, 0, pathBuffer);

        // Insert the data into the chosen leaf
        leaf.insertData(data, mbr, id, pathBuffer, overflowTable);

        // Update statistics
        stats.incrementData();
    }


    /**
       * Inserts data into the RTree at a specific level of the tree hierarchy.
       * This specialized insertion method provides fine-grained control over the insertion
       * process by allowing data to be placed at a specified tree level. This is particularly
       * useful for bulk loading and tree reorganization operations.
       *
       * @param data          The node data to be inserted containing the payload information
       *                      that will be stored in the tree node
       * @param mbr           The minimum bounding rectangle that spatially contains the data.
       *                      Must have the same dimension as the tree's configured dimension
       * @param id            The unique identifier for the data entry. Used to reference
       *                      the object within the tree structure
       * @param level         The target level in the tree where the data should be inserted.
       *                      Level 0 represents leaf nodes, with higher values indicating
       *                      internal nodes closer to the root
       * @param overflowTable A boolean array tracking node overflow status at each tree level.
       *                      Used during reinsertions and splits to prevent cascading overflows
       * @throws IllegalArgumentException if the mbr's dimension doesn't match the tree's dimension
       *                                 or if the specified level is invalid
       */
    @Override
    protected void insertDataImpl(NodeData data, Region mbr, int id, int level, boolean[] overflowTable) {
        assert mbr.getDimension() == dimension;

        // Pre-allocate the path buffer with estimated capacity to reduce resizing
        Stack<Integer> pathBuffer = new Stack<>();
        pathBuffer.ensureCapacity(stats.getTreeHeight());

        // Read root node once and reuse
        BaseNode root = readNode(rootID);

        // Choose the appropriate node at the specified level for insertion
        BaseNode targetNode = root.chooseSubtree(mbr, level, pathBuffer);

        // Insert the data at the chosen node
        targetNode.insertData(data, mbr, id, pathBuffer, overflowTable);

        // No need to update stats.incrementData() here as the main insertData method does it
    }


    /**
      * Deletes data from the RTree based on its spatial shape and ID.
      * This method serves as the main entry point for data deletion operations.
      * The deletion process involves:
      * 1. Validating the input parameters
      * 2. Finding the leaf node containing the data using the shape's MBR
      * 3. Removing the data entry and adjusting the tree structure if needed
      * 4. Updating tree statistics
      *
      * Note: The shape must exactly match the one used during insertion for
      * the deletion to succeed. Partial overlaps are not considered matches.
      *
      * @param shape The spatial shape representing the object's geometry
      * @param id    The unique identifier of the data entry to delete
      * @return      true if the data was found and deleted, false otherwise
      * @throws IllegalArgumentException if the shape's dimension doesn't match the tree's dimension
      * @throws NullPointerException if shape is null
      * @throws InvalidPageException if there's an error accessing the tree nodes
      */
    @Override
    public boolean deleteData(IShape shape, int id) {
        // Validate input parameters
        if (shape == null) {
            throw new NullPointerException("deleteData: Shape cannot be null.");
        }

        // Validate dimension early to fail fast
        if (shape.getDimension() != dimension) {
            throw new IllegalArgumentException("deleteData: Shape has the wrong number of dimensions.");
        }

        // Extract MBR once and reuse
        Region mbr = shape.getMBR();

        // Delegate to implementation method
        return deleteDataImpl(mbr, id);
    }


    /**
      * Implements the data deletion logic for the RTree.
      * This method performs the following steps:
      * 1. Validates the MBR dimension matches the tree's dimension
      * 2. Creates a path buffer to track the traversal for rebalancing
      * 3. Locates the leaf node containing the target data entry
      * 4. Removes the entry and updates the tree structure
      * 5. Updates tree statistics if deletion is successful
      *
      * @param mbr The minimum bounding rectangle of the data to delete. Must have
      *           the same dimension as the tree's configured dimension
      * @param id  The unique identifier of the data entry to delete
      * @return true if the data was successfully deleted, false if the entry
      *         was not found in the tree
      * @throws AssertionError if the MBR dimension doesn't match the tree's dimension
      * @throws InvalidPageException if there's an error accessing tree nodes
      * @see #deleteData(IShape, int)
      */
    protected boolean deleteDataImpl(final Region mbr, int id) {
        assert mbr.getDimension() == dimension;

        // Track whether deletion was successful
        boolean deleted = false;

        // Create path buffer to track traversal path for potential rebalancing
        Stack<Integer> pathBuffer = new Stack<>();
        pathBuffer.ensureCapacity(stats.getTreeHeight()); // Pre-allocate capacity to minimize resizing

        // Read root node once and reuse
        BaseNode root = readNode(rootID);

        // Find the leaf containing the target data entry
        BaseLeaf targetLeaf = root.findLeaf(mbr, id, pathBuffer);

        // Perform deletion if the entry was found
        if (targetLeaf != null) {
            targetLeaf.deleteData(id, pathBuffer);
            stats.decrementData();
            deleted = true;
        }

        return deleted;
    }

    /**
      * Returns a string representation of the RTree, including its parameters,
      * statistics, and utilization percentage.
      *
      * @return A string representation of the RTree
      */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();

        // Append basic tree parameters
        sb.append("Dimension: ").append(dimension).append('\n')
          .append("Fill factor: ").append(fillFactor).append('\n')
          .append("Index capacity: ").append(indexCapacity).append('\n')
          .append("Leaf capacity: ").append(leafCapacity).append('\n');

        // Append R*-tree specific parameters if applicable
        if (treeVariant == SpatialIndex.RtreeVariantRstar) {
            sb.append("Near minimum overlap factor: ").append(nearMinimumOverlapFactor).append('\n')
              .append("Reinsert factor: ").append(reinsertFactor).append('\n')
              .append("Split distribution factor: ").append(splitDistributionFactor).append('\n')
              .append("Alpha distribution: ").append(alphaDistribution).append('\n');
        }

        // Calculate and append utilization percentage, avoiding division by zero
        long leafNodes = stats.getNumberOfNodesInLevel(0);
        String utilization = (leafNodes > 0)
            ? String.format("%.1f%%", 100.0 * stats.getNumberOfData() / ((double) leafNodes * leafCapacity))
            : "N/A";
        sb.append("Utilization: ").append(utilization).append('\n')
          .append(stats);

        return sb.toString();
    }

    //===========================
    // Bulk loading methods
    //===========================
    // New method to store pseudo-nodes for bulk loading
    //ArrayList<BulkLoader.Record> pseudoNodes = new ArrayList<>();

    /**
      * Stores a data entry for bulk loading into the RTree.
      * This method temporarily stores spatial data entries in a collection
      * that will be used later during the bulk loading process. Bulk loading
      * is more efficient than sequential insertions when loading large amounts
      * of data into an empty tree.
      *
      * The stored entries will be processed by the bulk loading algorithm
      * (e.g., STR - Sort-Tile-Recursive) when {@link #bulkLoadRTree(BulkLoadMethod)}
      * is called.
      *
      * @param data   The node data containing the payload information to be stored
      * @param region The spatial region representing the data entry's geometry.
      *              Must have the same dimension as the RTree
      * @param id     The unique identifier for the entry. Used to reference
      *              the object within the tree structure
      * @see #bulkLoadRTree(BulkLoadMethod)
      * @see BulkLoadMethod#BLM_STR
      */
    public void storePseudoNodes(NodeData data, Region region, int id) {
        pseudoNodes.add(new Data(data, region, id));
    }

    /**
      * Performs bulk loading of the RTree using the specified method.
      * Bulk loading is more efficient than sequential insertion when loading large amounts of data
      * into an empty tree. Currently supports the STR (Sort-Tile-Recursive) algorithm, which:
      * 1. Sorts the data along each dimension
      * 2. Partitions the sorted data into tiles
      * 3. Recursively builds tree levels bottom-up
      *
      * @param bulkLoadMethod The bulk loading algorithm to use (currently only BLM_STR is supported)
      * @throws IllegalArgumentException if an unsupported bulk load method is specified
      * @throws IllegalStateException if called when pseudoNodes collection is empty
      * @see BulkLoadMethod#BLM_STR
      * @see #storePseudoNodes(NodeData, Region, int) for adding data before bulk loading
      */
    public void bulkLoadRTree(BulkLoadMethod bulkLoadMethod) {
        // Calculate effective node capacities based on fill factor
        int effectiveIndexCapacity = (int) Math.floor(indexCapacity * fillFactor);
        int effectiveLeafCapacity = (int) Math.floor(leafCapacity * fillFactor);

        if (pseudoNodes.isEmpty()) {
            logger.warn("bulkLoadRTree: No data to load into the tree.");
            return;
        }

        if (bulkLoadMethod == BulkLoadMethod.BLM_STR) {
            BulkLoader bulkLoader = new BulkLoader();
            bulkLoader.bulkLoadUsingSTR(this, pseudoNodes, effectiveIndexCapacity, effectiveLeafCapacity);

            // Clear pseudoNodes collection to free memory after bulk loading
            pseudoNodes.clear();
            pseudoNodes.trimToSize();
        } else {
            logger.error("bulkLoadRTree: Unsupported bulk load method: {}", bulkLoadMethod);
            throw new IllegalArgumentException("bulkLoadRTree: Unsupported bulk load method: " + bulkLoadMethod);
        }
    }

    //TODO EXPERIMENTAL
//    public void bulkLoadIRTree(BulkLoadMethod bulkLoadMethod, int indexCapacity, int leafCapacity, IStore documentStore, IDocumentIndex invertedList) {
//        int index = (int) Math.floor(indexCapacity * fillFactor);
//        int leaf = (int) Math.floor(leafCapacity * fillFactor);
//
//        if(bulkLoadMethod == BulkLoadMethod.BLM_STR) {
//            BulkLoadSTR_IR bl = new BulkLoadSTR_IR();
//            bl.bulkLoadUsingSTR(this, pseudoNodes, documentStore, invertedList, index, leaf);
//        } else {
//            logger.error("createAndBulkLoadNewRTree: Unknown bulk load method.");
//            throw new IllegalArgumentException("createAndBulkLoadNewRTree: Unknown bulk load method.");
//        }
//    }


}

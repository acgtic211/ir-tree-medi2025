package org.ual.spatiotextualindex.irtree;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.documentindex.IDocumentIndex;
import org.ual.spatialindex.parameters.DatasetParameters;
import org.ual.spatialindex.rtreebase.BaseNode;
import org.ual.spatialindex.storage.IStore;
import org.ual.spatialindex.storage.WeightEntry;
import org.ual.spatialindex.storagemanager.IStorageManager;
import org.ual.spatialindex.storagemanager.PropertySet;
import org.ual.spatiotextualindex.irtreebase.IRTreeBase;

import java.util.ArrayList;

public class IRTreeNEW extends IRTreeBase {
    private static final Logger logger = LogManager.getLogger(IRTreeNEW.class);

    public IRTreeNEW(PropertySet propertySet, IStorageManager storageManager, DatasetParameters datasetParameters) {
        super(propertySet, storageManager, datasetParameters);
    }

    public ArrayList<WeightEntry> createIRTree(IStore ds, IDocumentIndex invertedFile) {
        // Implementation for creating the IRTree
        // This method should initialize the IRTree structure and set up any necessary parameters
        // based on the provided dataset and inverted file.
        BaseNode node = readNode(rootID);

        return irTraversal(ds, invertedFile, node);
    }

    private ArrayList<WeightEntry> irTraversal(IStore ds, IDocumentIndex invertedFile, BaseNode n) {
        if (n.getLevel() == 0) {
            invertedFile.create(n.getIdentifier());

            int child;
            for (child = 0; child < n.getChildrenCount(); child++) {
                int docID = n.getChildIdentifier(child);

                ArrayList<WeightEntry> document = ds.read(docID).weights;
                if (document == null) { // TODO DELETE THIS
                    System.out.println("Can't find document " + docID);
                    System.exit(-1);
                }
                invertedFile.addDocument(n.getIdentifier(), docID, document);
            }
            ArrayList<WeightEntry> pseudoDoc = invertedFile.store(n.getIdentifier());

            return pseudoDoc;

        } else {

            invertedFile.create(n.getIdentifier());
            logger.debug("Processing index node: {}", n.getIdentifier());

            int child;
            for (child = 0; child < n.getChildrenCount(); child++) {
                BaseNode nn = readNode(n.getChildIdentifier(child));
                ArrayList<WeightEntry> pseudoDoc = irTraversal(ds, invertedFile, nn);
                int docID = n.getChildIdentifier(child);

                if (pseudoDoc == null) {
                    System.out.println("Can't find document " + docID);
                    System.exit(-1);

                }
                invertedFile.addDocument(n.getIdentifier(), docID, pseudoDoc);
            }

            ArrayList<WeightEntry> pseudoDoc = invertedFile.store(n.getIdentifier());

            return pseudoDoc;
        }
    }
}

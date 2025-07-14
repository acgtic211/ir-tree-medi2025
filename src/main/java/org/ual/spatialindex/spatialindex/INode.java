package org.ual.spatialindex.spatialindex;

public interface INode extends IEntry {
    //int getChildrenCount();
    //int getChildIdentifier(int index) throws IndexOutOfBoundsException;
    //IShape getChildShape(int index) throws IndexOutOfBoundsException;
    int getLevel();
    boolean isIndex();
    boolean isLeaf();

    // TODO: TEST remove this method
    Region getMBR();

}

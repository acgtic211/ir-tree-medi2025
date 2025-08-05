package org.ual.spatialindex.spatialindex;

public interface INode extends IEntry {
    int getLevel();
    Region getMBR();
    boolean isIndex();
    boolean isLeaf();
}

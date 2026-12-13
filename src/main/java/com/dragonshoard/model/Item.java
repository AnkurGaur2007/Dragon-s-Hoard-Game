package com.dragonshoard.model;

/** One treasure instance in a level. */
public record Item(int id, String treasureId, String shapeId, String name, int value) {
    public int cells() {
        return PieceCatalog.byId(shapeId).cellCount();
    }

    public Shape shape() {
        return PieceCatalog.byId(shapeId);
    }

    public double density() {
        return (double) value / cells();
    }
}

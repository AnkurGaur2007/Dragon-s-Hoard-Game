package com.dragonshoard.model;

/** Placement of item {@code itemId}: rotated by {@code turns}, bounding box top-left at (x,y). */
public record Placement(int itemId, int turns, int x, int y) {
}

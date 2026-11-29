package com.voqii.slayercup.core;

import java.util.Arrays;

/** F1-style points by position plus a finisher point for every ranked driver. */
public final class PointsTable {
    private final int[] byPosition;
    private final int finisherPoint;

    public PointsTable(int[] byPosition, int finisherPoint) {
        if (byPosition == null) {
            throw new IllegalArgumentException("points list is null");
        }
        for (int p : byPosition) {
            if (p < 0) {
                throw new IllegalArgumentException("negative points value " + p);
            }
        }
        if (finisherPoint < 0) {
            throw new IllegalArgumentException("negative finisher point " + finisherPoint);
        }
        this.byPosition = byPosition.clone();
        this.finisherPoint = finisherPoint;
    }

    public int pointsFor(int position) {
        if (position < 1) {
            throw new IllegalArgumentException("position must be >= 1, got " + position);
        }
        return (position <= byPosition.length ? byPosition[position - 1] : 0) + finisherPoint;
    }

    public int[] byPosition() {
        return byPosition.clone();
    }

    public int finisherPoint() {
        return finisherPoint;
    }

    @Override
    public String toString() {
        return Arrays.toString(byPosition) + "+" + finisherPoint;
    }
}

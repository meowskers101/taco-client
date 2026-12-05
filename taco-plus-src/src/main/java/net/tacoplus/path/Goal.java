package net.tacoplus.path;

import net.minecraft.core.BlockPos;

public interface Goal {
    boolean isAt(int x, int y, int z);

    double heuristic(int x, int y, int z);

    String describe();

    static Goal block(BlockPos target) {
        int tx = target.getX();
        int ty = target.getY();
        int tz = target.getZ();
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return x == tx && y == ty && z == tz;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return octile(x - tx, z - tz) + Math.abs(y - ty) * 1.2;
            }

            @Override
            public String describe() {
                return tx + " " + ty + " " + tz;
            }
        };
    }

    static Goal xz(int tx, int tz) {
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return x == tx && z == tz;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return octile(x - tx, z - tz);
            }

            @Override
            public String describe() {
                return tx + " " + tz;
            }
        };
    }

    /** Stand anywhere the eyes are within reach of the block centre. */
    static Goal near(BlockPos target, double reach) {
        double cx = target.getX() + 0.5;
        double cy = target.getY() + 0.5;
        double cz = target.getZ() + 0.5;
        double r2 = reach * reach;
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                double dx = x + 0.5 - cx;
                double dy = y + 1.62 - cy;
                double dz = z + 0.5 - cz;
                return dx * dx + dy * dy + dz * dz <= r2;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                double h = octile((int) Math.round(x + 0.5 - cx), (int) Math.round(z + 0.5 - cz)) + Math.abs(y + 1 - cy);
                return Math.max(0.0, h - reach);
            }

            @Override
            public String describe() {
                return "near " + target.toShortString();
            }
        };
    }

    static double octile(int dx, int dz) {
        int ax = Math.abs(dx);
        int az = Math.abs(dz);
        int min = Math.min(ax, az);
        int max = Math.max(ax, az);
        return (max - min) + min * 1.41421356;
    }
}

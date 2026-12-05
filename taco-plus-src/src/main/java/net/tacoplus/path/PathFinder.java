package net.tacoplus.path;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;

/**
 * Incremental A* over standable block positions. Moves: walk (8 directions), step up one block,
 * drop down up to maxFall blocks. No block breaking or placing. Unloaded chunks are walls, so a
 * goal outside render distance yields a partial path to the closest point reached; the executor
 * re-plans from there as new chunks arrive.
 */
public final class PathFinder {
    public enum State { SEARCHING, FOUND, PARTIAL, FAILED }

    private static final int[][] DIRS = {
        {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private static final class Node {
        final int x;
        final int y;
        final int z;
        double g;
        double f;
        double h;
        Node parent;
        boolean closed;

        Node(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private final Level level;
    private final Goal goal;
    private final int maxFall;
    private final int maxNodes;
    private final boolean allowWater;
    private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
    private final PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
    private Node best;
    private State state = State.SEARCHING;
    private List<BlockPos> result = List.of();

    public PathFinder(Level level, BlockPos start, Goal goal, int maxFall, int maxNodes, boolean allowWater) {
        this.level = level;
        this.goal = goal;
        this.maxFall = maxFall;
        this.maxNodes = maxNodes;
        this.allowWater = allowWater;
        Node s = new Node(start.getX(), start.getY(), start.getZ());
        s.g = 0.0;
        s.h = goal.heuristic(s.x, s.y, s.z);
        s.f = s.h;
        this.nodes.put(BlockPos.asLong(s.x, s.y, s.z), s);
        this.open.add(s);
        this.best = s;
    }

    public State state() {
        return this.state;
    }

    public List<BlockPos> result() {
        return this.result;
    }

    public int explored() {
        return this.nodes.size();
    }

    /** Runs the search for at most budgetNanos. */
    public State step(long budgetNanos) {
        if (this.state != State.SEARCHING) {
            return this.state;
        }
        long deadline = System.nanoTime() + budgetNanos;
        int iter = 0;
        while (!this.open.isEmpty()) {
            if ((++iter & 63) == 0 && System.nanoTime() > deadline) {
                return this.state;
            }
            Node cur = this.open.poll();
            if (cur.closed) {
                continue;
            }
            cur.closed = true;
            if (this.goal.isAt(cur.x, cur.y, cur.z)) {
                this.finish(cur, State.FOUND);
                return this.state;
            }
            if (cur.h < this.best.h) {
                this.best = cur;
            }
            if (this.nodes.size() >= this.maxNodes) {
                break;
            }
            this.expand(cur);
        }
        if (this.best.parent == null) {
            this.state = State.FAILED;
        } else {
            this.finish(this.best, State.PARTIAL);
        }
        return this.state;
    }

    private void finish(Node end, State s) {
        List<BlockPos> path = new ArrayList<>();
        for (Node n = end; n != null; n = n.parent) {
            path.add(new BlockPos(n.x, n.y, n.z));
        }
        Collections.reverse(path);
        this.result = path;
        this.state = s;
        this.nodes.clear();
        this.open.clear();
    }

    private void expand(Node c) {
        for (int[] d : DIRS) {
            int nx = c.x + d[0];
            int nz = c.z + d[1];
            boolean diagonal = d[0] != 0 && d[1] != 0;
            if (!this.loaded(nx, nz)) {
                continue;
            }
            if (diagonal && (!this.bodyFree(c.x + d[0], c.y, c.z) || !this.bodyFree(c.x, c.y, c.z + d[1]))) {
                continue;
            }
            double base = diagonal ? 1.41421356 : 1.0;
            // walk
            if (this.bodyFree(nx, c.y, nz)) {
                if (this.standable(nx, c.y, nz)) {
                    this.relax(c, nx, c.y, nz, base + this.extra(nx, c.y, nz));
                } else {
                    // drop
                    for (int fall = 1; fall <= this.maxFall; fall++) {
                        int ny = c.y - fall;
                        if (!this.passable(nx, ny, nz)) {
                            break;
                        }
                        if (this.standable(nx, ny, nz)) {
                            this.relax(c, nx, ny, nz, base + 0.3 * fall + this.extra(nx, ny, nz));
                            break;
                        }
                    }
                }
            } else if (!diagonal && this.passable(c.x, c.y + 2, c.z) && this.bodyFree(nx, c.y + 1, nz) && this.standable(nx, c.y + 1, nz)) {
                // step up / jump
                this.relax(c, nx, c.y + 1, nz, base + 0.8 + this.extra(nx, c.y + 1, nz));
            }
        }
    }

    private void relax(Node from, int x, int y, int z, double cost) {
        long key = BlockPos.asLong(x, y, z);
        Node n = this.nodes.get(key);
        double g = from.g + cost;
        if (n == null) {
            n = new Node(x, y, z);
            n.h = this.goal.heuristic(x, y, z);
            this.nodes.put(key, n);
        } else if (n.closed || g >= n.g) {
            return;
        }
        n.g = g;
        n.f = g + n.h * 1.05;
        n.parent = from;
        this.open.add(n);
    }

    private double extra(int x, int y, int z) {
        BlockState feet = this.level.getBlockState(new BlockPos(x, y, z));
        return feet.getFluidState().is(FluidTags.WATER) ? 3.0 : 0.0;
    }

    private boolean loaded(int x, int z) {
        return this.level.hasChunk(x >> 4, z >> 4);
    }

    private boolean bodyFree(int x, int y, int z) {
        return this.passable(x, y, z) && this.passable(x, y + 1, z);
    }

    boolean passable(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState s = this.level.getBlockState(pos);
        if (s.isAir()) {
            return true;
        }
        if (dangerous(s)) {
            return false;
        }
        if (s.getFluidState().is(FluidTags.LAVA)) {
            return false;
        }
        if (!this.allowWater && s.getFluidState().is(FluidTags.WATER)) {
            return false;
        }
        return s.getCollisionShape(this.level, pos).isEmpty();
    }

    boolean standable(int x, int y, int z) {
        BlockPos below = new BlockPos(x, y - 1, z);
        BlockState s = this.level.getBlockState(below);
        if (s.isAir() || dangerous(s) || s.is(Blocks.MAGMA_BLOCK)) {
            return false;
        }
        VoxelShape shape = s.getCollisionShape(this.level, below);
        if (shape.isEmpty()) {
            return false;
        }
        double top = shape.max(Direction.Axis.Y);
        return top > 0.4 && top <= 1.0;
    }

    private static boolean dangerous(BlockState s) {
        return s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH)
            || s.is(Blocks.COBWEB) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)
            || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.LAVA);
    }
}

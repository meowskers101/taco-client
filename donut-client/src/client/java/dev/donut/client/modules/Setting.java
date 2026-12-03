package dev.donut.client.modules;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** A single configurable value owned by a {@link Module}. */
public abstract class Setting {
    private final String id;
    /** A fixed label, or one that reads the settings it depends on each time it is drawn. */
    private final Supplier<String> name;

    protected Setting(String id, String name) {
        this(id, () -> name);
    }

    protected Setting(String id, Supplier<String> name) {
        this.id = id;
        this.name = name;
    }

    public final String id() {
        return id;
    }

    public final String name() {
        return name.get();
    }

    public abstract String display();

    /** A bounded number drawn as a slider. */
    public static final class Number extends Setting {
        private final double min;
        private final double max;
        private final double step;
        private double value;

        public Number(String id, String name, double value, double min, double max, double step) {
            this(id, () -> name, value, min, max, step);
        }

        public Number(String id, Supplier<String> name, double value, double min, double max, double step) {
            super(id, name);
            this.min = min;
            this.max = max;
            this.step = step <= 0 ? 0 : step;
            this.value = snap(value);
        }

        public double value() {
            return value;
        }

        public void set(double next) {
            value = snap(next);
        }

        public double min() {
            return min;
        }

        public double max() {
            return max;
        }

        public double step() {
            return step;
        }

        public double fraction() {
            return max == min ? 0 : Math.clamp((value - min) / (max - min), 0, 1);
        }

        public void setFraction(double fraction) {
            set(min + (max - min) * Math.clamp(fraction, 0, 1));
        }

        private double snap(double raw) {
            if (!Double.isFinite(raw)) return min;
            double clamped = Math.clamp(raw, min, max);
            return step > 0 ? Math.round(clamped / step) * step : clamped;
        }

        @Override
        public String display() {
            if (step >= 1) return Long.toString(Math.round(value));
            return String.format(Locale.ROOT, "%.1f", value);
        }
    }

    /** An on/off switch. */
    public static final class Toggle extends Setting {
        private boolean value;

        public Toggle(String id, String name, boolean value) {
            super(id, name);
            this.value = value;
        }

        public boolean value() {
            return value;
        }

        public void set(boolean next) {
            value = next;
        }

        public void flip() {
            value = !value;
        }

        @Override
        public String display() {
            return value ? "On" : "Off";
        }
    }

    /** A fixed list of named modes. */
    public static final class Choice extends Setting {
        private final List<String> options;
        private int index;

        public Choice(String id, String name, List<String> options, String value) {
            super(id, name);
            this.options = List.copyOf(options);
            this.index = Math.max(0, this.options.indexOf(value));
        }

        public String value() {
            return options.isEmpty() ? "" : options.get(index);
        }

        public List<String> options() {
            return options;
        }

        public int index() {
            return index;
        }

        public void setIndex(int next) {
            if (options.isEmpty()) return;
            index = Math.floorMod(next, options.size());
        }

        public void next() {
            setIndex(index + 1);
        }

        @Override
        public String display() {
            return value();
        }
    }
}

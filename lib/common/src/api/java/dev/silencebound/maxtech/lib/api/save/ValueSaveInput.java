package dev.silencebound.maxtech.lib.api.save;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import java.util.Iterator;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** {@link SaveInput} over the game's view; made by {@link SaveViews#input}. */
record ValueSaveInput(ValueInput delegate) implements SaveInput {
    @Override
    public Set<String> keySet() {
        return delegate.keySet();
    }

    @Override
    public <T> Optional<T> read(String key, Codec<T> codec) {
        return delegate.read(key, codec);
    }

    @Override
    public Optional<SaveInput> child(String key) {
        return delegate.child(key).map(ValueSaveInput::new);
    }

    @Override
    public SaveInput childOrEmpty(String key) {
        return new ValueSaveInput(delegate.childOrEmpty(key));
    }

    @Override
    public Optional<ChildList> childrenList(String key) {
        return delegate.childrenList(key).map(Children::new);
    }

    @Override
    public ChildList childrenListOrEmpty(String key) {
        return new Children(delegate.childrenListOrEmpty(key));
    }

    @Override
    public <T> Optional<TypedList<T>> list(String key, Codec<T> codec) {
        return delegate.list(key, codec).map(Typed::new);
    }

    @Override
    public <T> TypedList<T> listOrEmpty(String key, Codec<T> codec) {
        return new Typed<>(delegate.listOrEmpty(key, codec));
    }

    @Override
    public boolean getBooleanOr(String key, boolean fallback) {
        return delegate.getBooleanOr(key, fallback);
    }

    @Override
    public byte getByteOr(String key, byte fallback) {
        return delegate.getByteOr(key, fallback);
    }

    @Override
    public int getShortOr(String key, short fallback) {
        return delegate.getShortOr(key, fallback);
    }

    @Override
    public Optional<Integer> getInt(String key) {
        return delegate.getInt(key);
    }

    @Override
    public int getIntOr(String key, int fallback) {
        return delegate.getIntOr(key, fallback);
    }

    @Override
    public Optional<Long> getLong(String key) {
        return delegate.getLong(key);
    }

    @Override
    public long getLongOr(String key, long fallback) {
        return delegate.getLongOr(key, fallback);
    }

    @Override
    public float getFloatOr(String key, float fallback) {
        return delegate.getFloatOr(key, fallback);
    }

    @Override
    public double getDoubleOr(String key, double fallback) {
        return delegate.getDoubleOr(key, fallback);
    }

    @Override
    public Optional<String> getString(String key) {
        return delegate.getString(key);
    }

    @Override
    public String getStringOr(String key, String fallback) {
        return delegate.getStringOr(key, fallback);
    }

    @Override
    public Optional<int[]> getIntArray(String key) {
        return delegate.getIntArray(key);
    }

    private record Children(ValueInput.ValueInputList list) implements ChildList {
        @Override
        public boolean isEmpty() {
            return list.isEmpty();
        }

        @Override
        public Stream<SaveInput> stream() {
            return list.stream().map(ValueSaveInput::new);
        }

        @Override
        public Iterator<SaveInput> iterator() {
            Iterator<ValueInput> inner = list.iterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return inner.hasNext();
                }

                @Override
                public SaveInput next() {
                    return new ValueSaveInput(inner.next());
                }
            };
        }
    }

    private record Typed<T>(ValueInput.TypedInputList<T> list) implements TypedList<T> {
        @Override
        public boolean isEmpty() {
            return list.isEmpty();
        }

        @Override
        public Stream<T> stream() {
            return list.stream();
        }

        @Override
        public Iterator<T> iterator() {
            return list.iterator();
        }
    }
}

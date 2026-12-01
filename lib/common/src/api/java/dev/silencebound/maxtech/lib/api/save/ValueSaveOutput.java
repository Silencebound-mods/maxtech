package dev.silencebound.maxtech.lib.api.save;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import org.jspecify.annotations.Nullable;

/** {@link SaveOutput} over the game's view; made by {@link SaveViews#output}. */
record ValueSaveOutput(ValueOutput delegate) implements SaveOutput {
    @Override
    public <T> void store(String key, Codec<T> codec, T value) {
        delegate.store(key, codec, value);
    }

    @Override
    public <T> void storeNullable(String key, Codec<T> codec, @Nullable T value) {
        delegate.storeNullable(key, codec, value);
    }

    @Override
    public void putBoolean(String key, boolean value) {
        delegate.putBoolean(key, value);
    }

    @Override
    public void putByte(String key, byte value) {
        delegate.putByte(key, value);
    }

    @Override
    public void putShort(String key, short value) {
        delegate.putShort(key, value);
    }

    @Override
    public void putInt(String key, int value) {
        delegate.putInt(key, value);
    }

    @Override
    public void putLong(String key, long value) {
        delegate.putLong(key, value);
    }

    @Override
    public void putFloat(String key, float value) {
        delegate.putFloat(key, value);
    }

    @Override
    public void putDouble(String key, double value) {
        delegate.putDouble(key, value);
    }

    @Override
    public void putString(String key, String value) {
        delegate.putString(key, value);
    }

    @Override
    public void putIntArray(String key, int[] value) {
        delegate.putIntArray(key, value);
    }

    @Override
    public SaveOutput child(String key) {
        return new ValueSaveOutput(delegate.child(key));
    }

    @Override
    public ChildList childrenList(String key) {
        ValueOutput.ValueOutputList list = delegate.childrenList(key);
        return new ChildList() {
            @Override
            public SaveOutput addChild() {
                return new ValueSaveOutput(list.addChild());
            }

            @Override
            public void discardLast() {
                list.discardLast();
            }

            @Override
            public boolean isEmpty() {
                return list.isEmpty();
            }
        };
    }

    @Override
    public <T> TypedList<T> list(String key, Codec<T> codec) {
        ValueOutput.TypedOutputList<T> list = delegate.list(key, codec);
        return new TypedList<>() {
            @Override
            public void add(T value) {
                list.add(value);
            }

            @Override
            public boolean isEmpty() {
                return list.isEmpty();
            }
        };
    }

    @Override
    public void discard(String key) {
        delegate.discard(key);
    }

    @Override
    public boolean isEmpty() {
        return delegate.isEmpty();
    }
}

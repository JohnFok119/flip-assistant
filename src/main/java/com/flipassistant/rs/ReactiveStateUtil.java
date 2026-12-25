package com.flipassistant.rs;

import java.util.function.Function;

public final class ReactiveStateUtil {

    private ReactiveStateUtil() {
    }

    public static <A, B> ReactiveState<B> derive(ReactiveState<A> source, Function<A, B> transform) {
        ReactiveStateImpl<B> derived = new ReactiveStateImpl<>(transform.apply(source.get()));
        source.registerListener(value -> derived.set(transform.apply(value)));
        return derived;
    }
}

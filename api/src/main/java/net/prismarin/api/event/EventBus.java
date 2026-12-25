// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.event;

import java.util.function.Consumer;

public interface EventBus {

    <E extends PrismarinEvent> Subscription subscribe(Class<E> type, Consumer<? super E> handler);

    void publish(PrismarinEvent event);
}

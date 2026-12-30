// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.messaging;

import io.lettuce.core.resource.NettyCustomizer;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.handler.timeout.IdleStateHandler;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

// A host that loses power or a firewall that forgets a connection says nothing to the other end. The subscription only
// listens, so it would wait for messages until the next restart. A connection that hears nothing for a while, not even
// the answer to the regular ping, is closed here, and Lettuce opens a new one by itself.
final class RedisSilence implements NettyCustomizer {

    private final Duration limit;

    RedisSilence(Duration limit) {
        this.limit = limit;
    }

    @Override
    public void afterChannelInitialized(Channel channel) {
        channel.pipeline().addFirst(new Guard(limit));
    }

    private static final class Guard extends IdleStateHandler {

        Guard(Duration limit) {
            super(limit.toMillis(), 0L, 0L, TimeUnit.MILLISECONDS);
        }

        @Override
        protected void channelIdle(ChannelHandlerContext context, IdleStateEvent event) {
            context.close();
        }
    }
}

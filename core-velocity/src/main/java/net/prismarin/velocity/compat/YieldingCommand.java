// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;

final class YieldingCommand {

    static final String ARGUMENTS = "arguments";

    private static final String[] NONE = new String[0];

    private record Call(CommandSource source, String alias, String[] arguments) implements SimpleCommand.Invocation {
    }

    private YieldingCommand() {
        throw new AssertionError();
    }

    // Only a plain requires on the root literal makes the name unknown, so that Velocity forwards the line with its
    // arguments and the tab completion to the backend; a refused SimpleCommand with arguments is a swallowed error.
    static BrigadierCommand create(String alias, SimpleCommand command, BiPredicate<CommandSource, String> yields) {
        return new BrigadierCommand(LiteralArgumentBuilder.<CommandSource>literal(alias)
                .requires(source -> !yields.test(source, alias))
                .requiresWithContext((context, reader) -> reader.canRead()
                        || command.hasPermission(new Call(context.getSource(), alias, NONE)))
                .executes(context -> run(command, new Call(context.getSource(), alias, NONE)))
                .then(RequiredArgumentBuilder.<CommandSource, String>argument(ARGUMENTS,
                                StringArgumentType.greedyString())
                        .requiresWithContext((context, reader) -> command.hasPermission(new Call(context.getSource(),
                                alias, split(typed(context)))))
                        .suggests((context, builder) -> suggest(command, new Call(context.getSource(), alias,
                                split(builder.getRemaining())), builder))
                        .executes(context -> run(command, new Call(context.getSource(), alias,
                                split(context.getArgument(ARGUMENTS, String.class)))))));
    }

    private static int run(SimpleCommand command, Call call) {
        command.execute(call);
        return Command.SINGLE_SUCCESS;
    }

    private static CompletableFuture<Suggestions> suggest(SimpleCommand command, Call call,
                                                          SuggestionsBuilder builder) {
        if (!command.hasPermission(call)) {
            return Suggestions.empty();
        }
        SuggestionsBuilder offset = builder.createOffset(builder.getStart()
                + builder.getRemaining().lastIndexOf(' ') + 1);
        return command.suggestAsync(call).thenApply(values -> {
            values.forEach(offset::suggest);
            return offset.build();
        });
    }

    private static String typed(CommandContextBuilder<CommandSource> context) {
        ParsedArgument<CommandSource, ?> argument = context.getArguments().get(ARGUMENTS);
        return argument != null && argument.getResult() instanceof String text ? text : "";
    }

    private static String[] split(String text) {
        return text.isEmpty() ? NONE : text.split(" ", -1);
    }
}

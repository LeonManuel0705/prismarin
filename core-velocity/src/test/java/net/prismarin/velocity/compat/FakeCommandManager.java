// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.Command;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class FakeCommandManager implements CommandManager {

    enum Outcome {
        EXECUTED,
        FORWARDED,
        SYNTAX_ERROR
    }

    record Meta(Collection<String> getAliases, Object getPlugin) implements CommandMeta {

        @Override
        public Collection<CommandNode<CommandSource>> getHints() {
            return List.of();
        }
    }

    private record Call(CommandSource source, String alias, String[] arguments) implements SimpleCommand.Invocation {
    }

    private final Map<String, Meta> metas = new LinkedHashMap<>();
    private final Map<String, Command> commands = new LinkedHashMap<>();
    private final CommandDispatcher<CommandSource> dispatcher = new CommandDispatcher<>();

    void take(Object plugin, String... aliases) {
        register(new Meta(List.of(aliases), plugin), (SimpleCommand) invocation -> {
        });
    }

    Command command(String alias) {
        return commands.get(alias);
    }

    Outcome run(CommandSource source, String line) {
        try {
            dispatcher.execute(dispatcher.parse(line, source));
            return Outcome.EXECUTED;
        } catch (CommandSyntaxException e) {
            return e.getType().equals(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand())
                    ? Outcome.FORWARDED : Outcome.SYNTAX_ERROR;
        }
    }

    Optional<List<String>> complete(CommandSource source, String line) {
        int space = line.indexOf(' ');
        if (!hasCommand(space < 0 ? line : line.substring(0, space), source)) {
            return Optional.empty();
        }
        return Optional.of(dispatcher.getCompletionSuggestions(dispatcher.parse(line, source)).join().getList()
                .stream().map(Suggestion::getText).toList());
    }

    @Override
    public CommandMeta.Builder metaBuilder(String alias) {
        List<String> aliases = new ArrayList<>(List.of(alias.toLowerCase(Locale.ROOT)));
        Object[] plugin = new Object[1];
        return new CommandMeta.Builder() {
            @Override
            public CommandMeta.Builder aliases(String... more) {
                for (String name : more) {
                    aliases.add(name.toLowerCase(Locale.ROOT));
                }
                return this;
            }

            @Override
            public CommandMeta.Builder hint(CommandNode<CommandSource> node) {
                return this;
            }

            @Override
            public CommandMeta.Builder plugin(Object owner) {
                plugin[0] = owner;
                return this;
            }

            @Override
            public CommandMeta build() {
                return new Meta(List.copyOf(aliases), plugin[0]);
            }
        };
    }

    @Override
    public CommandMeta.Builder metaBuilder(BrigadierCommand command) {
        return metaBuilder(command.getNode().getName());
    }

    @Override
    public void register(BrigadierCommand command) {
        register(metaBuilder(command).build(), command);
    }

    @Override
    public void register(CommandMeta meta, Command command) {
        for (String alias : meta.getAliases()) {
            metas.put(alias, new Meta(meta.getAliases(), meta.getPlugin()));
            commands.put(alias, command);
            dispatcher.getRoot().removeChildByName(alias);
            dispatcher.getRoot().addChild(switch (command) {
                case BrigadierCommand brigadier -> copy(brigadier.getNode(), alias);
                case SimpleCommand simple -> velocityLayout(alias, simple);
                default -> throw new UnsupportedOperationException();
            });
        }
    }

    private static LiteralCommandNode<CommandSource> copy(LiteralCommandNode<CommandSource> node, String alias) {
        if (node.getName().equals(alias)) {
            return node;
        }
        LiteralArgumentBuilder<CommandSource> builder = LiteralArgumentBuilder.<CommandSource>literal(alias)
                .requires(node.getRequirement())
                .requiresWithContext(node.getContextRequirement())
                .executes(node.getCommand());
        node.getChildren().forEach(builder::then);
        return builder.build();
    }

    private static LiteralCommandNode<CommandSource> velocityLayout(String alias, SimpleCommand command) {
        LiteralCommandNode<CommandSource> literal = LiteralArgumentBuilder.<CommandSource>literal(alias)
                .requiresWithContext((context, reader) -> reader.canRead()
                        || command.hasPermission(call(context, alias)))
                .executes(context -> {
                    command.execute(new Call(context.getSource(), alias, new String[0]));
                    return 1;
                })
                .build();
        literal.addChild(RequiredArgumentBuilder.<CommandSource, String>argument("arguments",
                        StringArgumentType.greedyString())
                .requiresWithContext((context, reader) -> command.hasPermission(call(context, alias)))
                .suggests((context, builder) -> {
                    String typed = builder.getRemaining();
                    Call call = new Call(context.getSource(), alias, typed.isEmpty() ? new String[0]
                            : typed.split(" ", -1));
                    if (!command.hasPermission(call)) {
                        return Suggestions.empty();
                    }
                    SuggestionsBuilder offset = builder.createOffset(builder.getStart() + typed.lastIndexOf(' ') + 1);
                    return command.suggestAsync(call).thenApply(values -> {
                        values.forEach(offset::suggest);
                        return offset.build();
                    });
                })
                .executes(context -> {
                    command.execute(new Call(context.getSource(), alias,
                            context.getArgument("arguments", String.class).split(" ", -1)));
                    return 1;
                })
                .build());
        return literal;
    }

    private static Call call(CommandContextBuilder<CommandSource> context, String alias) {
        ParsedArgument<CommandSource, ?> arguments = context.getArguments().get("arguments");
        return new Call(context.getSource(), alias, arguments == null ? new String[0]
                : ((String) arguments.getResult()).split(" ", -1));
    }

    @Override
    public void unregister(String alias) {
        metas.remove(alias);
        commands.remove(alias);
        dispatcher.getRoot().removeChildByName(alias);
    }

    @Override
    public void unregister(CommandMeta meta) {
        meta.getAliases().forEach(this::unregister);
    }

    @Override
    public CommandMeta getCommandMeta(String alias) {
        return metas.get(alias.toLowerCase(Locale.ROOT));
    }

    @Override
    public CompletableFuture<Boolean> executeAsync(CommandSource source, String cmdLine) {
        return CompletableFuture.completedFuture(false);
    }

    @Override
    public CompletableFuture<Boolean> executeImmediatelyAsync(CommandSource source, String cmdLine) {
        return CompletableFuture.completedFuture(false);
    }

    @Override
    public CompletableFuture<List<String>> offerSuggestions(CommandSource source, String cmdLine) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public CompletableFuture<Suggestions> offerBrigadierSuggestions(CommandSource source, String cmdLine) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Collection<String> getAliases() {
        return List.copyOf(metas.keySet());
    }

    @Override
    public boolean hasCommand(String alias) {
        return metas.containsKey(alias.toLowerCase(Locale.ROOT));
    }

    @Override
    public boolean hasCommand(String alias, CommandSource source) {
        CommandNode<CommandSource> node = dispatcher.getRoot().getChild(alias.toLowerCase(Locale.ROOT));
        return node != null && node.canUse(source);
    }
}

package net.prismarin.velocity.compat;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.tree.CommandNode;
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
import java.util.concurrent.CompletableFuture;

final class FakeCommandManager implements CommandManager {

    record Meta(Collection<String> getAliases, Object getPlugin) implements CommandMeta {

        @Override
        public Collection<CommandNode<CommandSource>> getHints() {
            return List.of();
        }
    }

    private final Map<String, Meta> metas = new LinkedHashMap<>();
    private final Map<String, Command> commands = new LinkedHashMap<>();

    void take(Object plugin, String... aliases) {
        register(new Meta(List.of(aliases), plugin), (SimpleCommand) invocation -> {
        });
    }

    Command command(String alias) {
        return commands.get(alias);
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
        throw new UnsupportedOperationException();
    }

    @Override
    public void register(BrigadierCommand command) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void register(CommandMeta meta, Command command) {
        for (String alias : meta.getAliases()) {
            metas.put(alias, new Meta(meta.getAliases(), meta.getPlugin()));
            commands.put(alias, command);
        }
    }

    @Override
    public void unregister(String alias) {
        metas.remove(alias);
        commands.remove(alias);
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
        return hasCommand(alias);
    }
}

package net.prismarin.velocity.compat;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;

final class YieldingCommand implements SimpleCommand {

    private final SimpleCommand command;
    private final BiPredicate<CommandSource, String> yields;

    YieldingCommand(SimpleCommand command, BiPredicate<CommandSource, String> yields) {
        this.command = command;
        this.yields = yields;
    }

    @Override
    public void execute(Invocation invocation) {
        command.execute(invocation);
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        return command.suggest(invocation);
    }

    @Override
    public CompletableFuture<List<String>> suggestAsync(Invocation invocation) {
        return command.suggestAsync(invocation);
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        String alias = invocation.alias();
        return (alias == null || !yields.test(invocation.source(), alias.toLowerCase(Locale.ROOT)))
                && command.hasPermission(invocation);
    }
}

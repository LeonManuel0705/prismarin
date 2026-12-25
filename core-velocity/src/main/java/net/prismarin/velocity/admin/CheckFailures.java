// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import java.util.concurrent.Executor;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;

final class CheckFailures {

    private final Logger logger;
    private final Executor afterQuiet;
    private int logins;
    private int switches;
    private String player;
    private String cause;
    private boolean quiet;

    CheckFailures(Logger logger, Executor afterQuiet) {
        this.logger = logger;
        this.afterQuiet = afterQuiet;
    }

    synchronized void login(String name, Throwable error) {
        logins++;
        failed(name, error);
    }

    synchronized void serverSwitch(String name, Throwable error) {
        switches++;
        failed(name, error);
    }

    private void failed(String name, Throwable error) {
        player = name;
        cause = cause(error);
        if (!quiet) {
            warn();
        }
    }

    static String cause(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        if (root instanceof TimeoutException && root.getMessage() == null) {
            return "the storage did not answer in time";
        }
        return root.toString().lines().findFirst().orElse("");
    }

    private void warn() {
        logger.warn("Could not check the punishments of {} ({}), a ban or a mute has no effect before the storage "
                + "answers again. Not checked since the last warning: logins {}, server switches {}", player, cause,
                logins, switches);
        logins = 0;
        switches = 0;
        quiet = true;
        afterQuiet.execute(this::quietOver);
    }

    private synchronized void quietOver() {
        quiet = false;
        if (logins + switches > 0) {
            warn();
        }
    }
}

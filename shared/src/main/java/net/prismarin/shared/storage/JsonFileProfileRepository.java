// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Logger;
import java.util.stream.Stream;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.profile.PlayerProfile;

public final class JsonFileProfileRepository implements ProfileRepository {

    private static final Logger LOGGER = Logger.getLogger(JsonFileProfileRepository.class.getName());
    private static final int STRIPES = 64;

    private final Path directory;
    private final Gson gson = new Gson();
    private final ReentrantLock[] locks = new ReentrantLock[STRIPES];

    public JsonFileProfileRepository(Path dataDirectory) {
        this.directory = dataDirectory.resolve("profiles");
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (int i = 0; i < STRIPES; i++) {
            locks[i] = new ReentrantLock();
        }
    }

    @Override
    public List<UUID> ids() {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".json"))
                    .map(name -> name.substring(0, name.length() - ".json".length()))
                    .flatMap(name -> {
                        try {
                            return Stream.of(UUID.fromString(name));
                        } catch (IllegalArgumentException e) {
                            return Stream.empty();
                        }
                    })
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Optional<PlayerProfile> find(UUID uuid) {
        ReentrantLock lock = lockFor(uuid);
        lock.lock();
        try {
            return readUnlocked(uuid);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void save(PlayerProfile profile) {
        ReentrantLock lock = lockFor(profile.getUuid());
        lock.lock();
        try {
            StoredProfile stored = toStored(profile);
            Optional<PlayerProfile> existing = readUnlocked(profile.getUuid());
            if (existing.isPresent()) {
                stored.balances = balancesOf(existing.get());
            }
            writeUnlocked(profile.getUuid(), stored);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public EconomyResult incrementCurrency(UUID uuid, Currency currency, long delta, boolean allowNegative) {
        ReentrantLock lock = lockFor(uuid);
        lock.lock();
        try {
            Optional<PlayerProfile> found = readUnlocked(uuid);
            if (found.isEmpty()) {
                return EconomyResult.failure(EconomyResult.FailureReason.PROFILE_NOT_LOADED, 0L);
            }
            PlayerProfile profile = found.get();
            long current = profile.balance(currency);
            long updated = saturatedAdd(current, delta);
            if (!allowNegative && updated < 0) {
                return EconomyResult.failure(EconomyResult.FailureReason.INSUFFICIENT_FUNDS, current);
            }
            profile.balance(currency, updated);
            writeUnlocked(uuid, toStored(profile));
            return EconomyResult.success(updated);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public EconomyResult setCurrency(UUID uuid, Currency currency, long value) {
        ReentrantLock lock = lockFor(uuid);
        lock.lock();
        try {
            Optional<PlayerProfile> found = readUnlocked(uuid);
            if (found.isEmpty()) {
                return EconomyResult.failure(EconomyResult.FailureReason.PROFILE_NOT_LOADED, 0L);
            }
            PlayerProfile profile = found.get();
            profile.balance(currency, value);
            writeUnlocked(uuid, toStored(profile));
            return EconomyResult.success(value);
        } finally {
            lock.unlock();
        }
    }

    private static long saturatedAdd(long current, long delta) {
        try {
            return Math.addExact(current, delta);
        } catch (ArithmeticException e) {
            return delta > 0 ? Long.MAX_VALUE : Long.MIN_VALUE;
        }
    }

    private Optional<PlayerProfile> readUnlocked(UUID uuid) {
        Path file = fileFor(uuid);
        if (Files.notExists(file)) {
            return Optional.empty();
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            StoredProfile stored = gson.fromJson(json, StoredProfile.class);
            if (stored == null || stored.uuid == null || stored.name == null || stored.locale == null) {
                throw new JsonParseException("no profile");
            }
            return Optional.of(toProfile(stored));
        } catch (CharacterCodingException | JsonParseException | IllegalArgumentException e) {
            setAside(uuid, file);
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Without this the player could never join again. The file is kept, so what is in it can still be saved.
    private void setAside(UUID uuid, Path file) {
        Path kept = directory.resolve(uuid + ".json.broken");
        for (int number = 2; Files.exists(kept); number++) {
            kept = directory.resolve(uuid + ".json.broken-" + number);
        }
        try {
            Files.move(file, kept);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        LOGGER.warning("The profile of " + uuid + " cannot be read, the player starts with a new one. The old file is"
                + " kept as profiles/" + kept.getFileName() + ", to use it again repair it and rename it to " + uuid
                + ".json while the player is offline.");
    }

    private void writeUnlocked(UUID uuid, StoredProfile stored) {
        Path file = fileFor(uuid);
        Path temp = directory.resolve(uuid + ".json.tmp");
        try {
            writeThrough(temp, gson.toJson(stored));
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Renamed before its content is on the disk, a file can be empty after a power cut.
    private static void writeThrough(Path file, String text) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer content = StandardCharsets.UTF_8.encode(text);
            while (content.hasRemaining()) {
                channel.write(content);
            }
            channel.force(false);
        }
    }

    private Path fileFor(UUID uuid) {
        return directory.resolve(uuid + ".json");
    }

    private ReentrantLock lockFor(UUID uuid) {
        return locks[Math.floorMod(uuid.hashCode(), STRIPES)];
    }

    private static StoredProfile toStored(PlayerProfile profile) {
        StoredProfile stored = new StoredProfile();
        stored.uuid = profile.getUuid().toString();
        stored.name = profile.getName();
        stored.firstJoin = profile.getFirstJoin().toEpochMilli();
        stored.lastSeen = profile.getLastSeen().toEpochMilli();
        stored.locale = profile.getLocale();
        stored.balances = balancesOf(profile);
        stored.level = profile.getLevel();
        stored.xp = profile.getXp();
        stored.settings = new HashMap<>(profile.getSettings());
        return stored;
    }

    private static Map<String, Long> balancesOf(PlayerProfile profile) {
        Map<String, Long> balances = new HashMap<>();
        profile.balances().forEach((currency, value) -> balances.put(currency.id(), value));
        return balances;
    }

    private static Map<Currency, Long> readBalances(StoredProfile stored) {
        Map<Currency, Long> balances = new HashMap<>();
        if (stored.balances != null) {
            stored.balances.forEach((id, value) -> balances.put(Currency.of(id), value));
        }
        if (stored.coins != null) {
            balances.putIfAbsent(Currency.COINS, stored.coins);
        }
        if (stored.gems != null) {
            balances.putIfAbsent(Currency.GEMS, stored.gems);
        }
        return balances;
    }

    private static PlayerProfile toProfile(StoredProfile stored) {
        return new PlayerProfile(
                UUID.fromString(stored.uuid),
                stored.name,
                Instant.ofEpochMilli(stored.firstJoin),
                Instant.ofEpochMilli(stored.lastSeen),
                stored.locale,
                readBalances(stored),
                stored.level,
                stored.xp,
                stored.settings == null ? new HashMap<>() : stored.settings
        );
    }

    private static final class StoredProfile {
        String uuid;
        String name;
        long firstJoin;
        long lastSeen;
        String locale;
        Map<String, Long> balances;
        Long coins;
        Long gems;
        int level;
        long xp;
        Map<String, String> settings;
    }
}

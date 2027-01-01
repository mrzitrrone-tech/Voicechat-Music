/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.source.youtube.PoTokenBackend;
import dev.valkdz.cdisc.audio.source.youtube.TokenCache;
import dev.valkdz.cdisc.audio.source.youtube.VisitorRenewal;
import dev.valkdz.cdisc.util.Tasks;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.plugin.Plugin;

public final class PoTokenService {
    private static final long RETRY_TICKS = 6000L;
    private static final double REFRESH_AT = 0.8;
    private static final long RENEWAL_TTL_SECONDS = 3600L;
    private static final long WATCHDOG_TICKS = 600L;
    private static final long TICKS_PER_SECOND = 20L;
    private final Main plugin;
    private final PoTokenBackend backend;
    private final VisitorRenewal renewal = new VisitorRenewal();
    private final TokenCache cache;
    private Tasks.Handle task;
    private Tasks.Handle watchdog;
    private volatile long seenStamp;
    private volatile int generation;
    private final Set<String> refused = ConcurrentHashMap.newKeySet();
    private static volatile PoTokenService current;

    public static void reportNotAttested() {
        PoTokenService service = current;
        if (service != null) {
            service.identityRefused();
        }
    }

    public PoTokenService(Main plugin) {
        this.plugin = plugin;
        this.backend = new PoTokenBackend("CDisc/" + plugin.getDescription().getVersion());
        this.cache = new TokenCache(plugin.getDataFolder());
    }

    public boolean isEnabled() {
        return !this.plugin.cdiscConfig().getPoTokenBackendUrl().isBlank();
    }

    public void start() {
        long remaining;
        this.stop();
        current = this;
        TokenCache.Entry stored = this.cache.read();
        long l = remaining = stored != null && stored.isUsable() ? stored.remainingSeconds() : 0L;
        if (stored != null && stored.isUsable()) {
            this.seenStamp = this.cache.lastModified();
            this.install(stored.poToken(), stored.visitorData());
        }
        if (remaining > 0L) {
            this.plugin.getLogger().info("YouTube proof-of-origin pair restored from backend-youtube-tokens.json; renewing in " + remaining / 60L + " min.");
            this.schedule((long)((double)remaining * 0.8) * 20L);
        } else {
            this.schedule(20L);
        }
        this.startWatchdog();
    }

    public void stop() {
        if (current == this) {
            current = null;
        }
        ++this.generation;
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
        if (this.watchdog != null) {
            this.watchdog.cancel();
            this.watchdog = null;
        }
    }

    private void identityRefused() {
        String identity = VisitorRenewal.identityOf(this.plugin.cdiscConfig().getVisitorData());
        if (identity == null || !this.refused.add(identity)) {
            return;
        }
        this.plugin.getLogger().warning("YouTube will not attest the visitor identity " + identity + " any more, so tracks play about a minute and stop. It still renews perfectly well \u2014 the refusal shows up only in playback \u2014 so it is struck off and another is being found.");
        this.hop(this.generation, () -> {
            if (this.task != null) {
                this.task.cancel();
            }
            this.schedule(20L);
        });
    }

    private void schedule(long delayTicks) {
        int gen = this.generation;
        this.task = Tasks.asyncLater((Plugin)this.plugin, () -> this.refresh(gen), Math.max(1L, delayTicks));
    }

    private void startWatchdog() {
        int gen = this.generation;
        this.watchdog = Tasks.asyncTimer((Plugin)this.plugin, () -> {
            if (gen != this.generation || !this.plugin.isEnabled()) {
                return;
            }
            long stamp = this.cache.lastModified();
            if (stamp == 0L || stamp == this.seenStamp) {
                return;
            }
            TokenCache.Entry entry = this.cache.read();
            if (entry == null || !entry.isUsable()) {
                return;
            }
            this.seenStamp = stamp;
            this.hop(gen, () -> {
                this.install(entry.poToken(), entry.visitorData());
                this.plugin.getLogger().info("YouTube proof-of-origin pair reloaded: backend-youtube-tokens.json changed underneath us.");
            });
        }, 600L, 600L);
    }

    private void refresh(int gen) {
        if (gen != this.generation || !this.plugin.isEnabled()) {
            return;
        }
        int timeout = this.plugin.cdiscConfig().getPoTokenTimeoutSeconds();
        String chosen = this.usable(this.configuredIdentity());
        if (chosen == null) {
            chosen = this.usable(this.cachedIdentity());
        }
        if (chosen != null && this.renewed(gen, chosen, timeout)) {
            return;
        }
        if (this.isEnabled() && this.fetched(gen, timeout)) {
            return;
        }
        if (chosen == null && !this.isEnabled()) {
            this.plugin.getLogger().warning("No YouTube pair and no token server: tracks will play about a minute and stop. Either paste a pair into tokens.yml, or set youtube.po-token-backend.url in sources.yml to a server that can earn one.");
        }
        this.hop(gen, () -> this.schedule(6000L));
    }

    private boolean renewed(int gen, String identity, int timeout) {
        try {
            String visitorData = this.renewal.renew(identity, timeout);
            String token = this.poTokenFor(identity);
            this.hop(gen, () -> this.apply(gen, token, visitorData, 3600L, "renewal"));
            return true;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("Couldn't renew the YouTube visitor identity " + identity + ": " + PoTokenService.describe(e));
            return false;
        }
    }

    private boolean fetched(int gen, int timeout) {
        try {
            PoTokenBackend.Pair pair = this.backend.fetch(this.plugin.cdiscConfig().getPoTokenBackendUrl(), this.plugin.cdiscConfig().getPoTokenBackendPassword(), timeout);
            this.hop(gen, () -> this.apply(gen, pair.poToken(), pair.visitorData(), pair.expiresInSeconds(), "token server"));
            return true;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("Couldn't get a proof-of-origin pair from " + this.plugin.cdiscConfig().getPoTokenBackendUrl() + ": " + PoTokenService.describe(e));
            return false;
        }
    }

    private String configuredIdentity() {
        return VisitorRenewal.identityOf(this.plugin.cdiscConfig().tokens().youtubeVisitorData());
    }

    private String usable(String identity) {
        if (identity == null || identity.isBlank()) {
            return null;
        }
        return this.refused.contains(identity) ? null : identity;
    }

    private String cachedIdentity() {
        TokenCache.Entry stored = this.cache.read();
        return stored == null ? null : stored.visitorId();
    }

    private String poTokenFor(String identity) {
        TokenCache.Entry stored = this.cache.read();
        if (stored != null && identity.equals(stored.visitorId()) && stored.poToken() != null) {
            return stored.poToken();
        }
        String configured = this.plugin.cdiscConfig().tokens().youtubePoToken();
        return !configured.isBlank() && identity.equals(this.configuredIdentity()) ? configured : "";
    }

    private void apply(int gen, String poToken, String visitorData, long expiresInSeconds, String source) {
        if (gen != this.generation || !this.plugin.isEnabled()) {
            return;
        }
        this.install(poToken, visitorData);
        this.plugin.cdiscConfig().tokens().save();
        long ttl = expiresInSeconds > 0L ? expiresInSeconds : 3600L;
        try {
            this.cache.write(poToken, visitorData, ttl, source);
            this.seenStamp = this.cache.lastModified();
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("Couldn't write backend-youtube-tokens.json: " + PoTokenService.describe(e));
        }
        long nextSeconds = Math.max(60L, (long)((double)ttl * 0.8));
        this.plugin.getLogger().info("YouTube proof-of-origin pair installed from " + source + "; renewing in " + nextSeconds / 60L + " min.");
        this.schedule(nextSeconds * 20L);
    }

    private void install(String poToken, String visitorData) {
        this.plugin.cdiscConfig().tokens().setYoutubePoToken(poToken == null ? "" : poToken);
        this.plugin.cdiscConfig().tokens().setYoutubeVisitorData(visitorData == null ? "" : visitorData);
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.toString() : message;
    }

    private void hop(int gen, Runnable action) {
        if (gen != this.generation || !this.plugin.isEnabled()) {
            return;
        }
        try {
            Tasks.global((Plugin)this.plugin, action);
        }
        catch (IllegalStateException illegalStateException) {
            // empty catch block
        }
    }
}


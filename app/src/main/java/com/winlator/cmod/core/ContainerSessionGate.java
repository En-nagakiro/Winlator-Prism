package com.winlator.cmod.core;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/** Serializes prefix mutations with Wine startup. Leases last only for the operation/session. */
public final class ContainerSessionGate {
    private static final class SessionLease {
        final long token;
        final WeakReference<Object> ownerRef;
        final BooleanSupplier livenessCheck;

        SessionLease(long token, Object owner, BooleanSupplier livenessCheck) {
            this.token = token;
            this.ownerRef = owner != null ? new WeakReference<>(owner) : null;
            this.livenessCheck = livenessCheck;
        }

        boolean hasOwnerTracking() {
            return ownerRef != null || livenessCheck != null;
        }

        boolean isStale() {
            if (ownerRef != null && ownerRef.get() == null) return true;
            if (livenessCheck != null) {
                try {
                    return !livenessCheck.getAsBoolean();
                } catch (Throwable ignored) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final AtomicLong nextToken = new AtomicLong(0L);
    private static final Map<Integer, SessionLease> sessions = new HashMap<>();
    private static final Set<Integer> edits = new HashSet<>();
    private static boolean maintenance;
    private static int transfers;

    private ContainerSessionGate() {}

    private static void pruneStaleSessions() {
        Iterator<Map.Entry<Integer, SessionLease>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().isStale()) {
                it.remove();
            }
        }
    }

    private static boolean checkLiveProcess(BooleanSupplier hasLiveSessionProcess) {
        if (hasLiveSessionProcess == null) return true;
        try {
            return hasLiveSessionProcess.getAsBoolean();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static synchronized boolean start(int id) {
        pruneStaleSessions();
        if (maintenance || edits.contains(id) || sessions.containsKey(id)) return false;
        sessions.put(id, new SessionLease(nextToken.incrementAndGet(), null, null));
        return true;
    }

    /**
     * Acquires a session lease tied to an owner object and liveness predicate (e.g., Activity state).
     * Returns a positive lease token on success, or 0L if busy.
     */
    public static synchronized long startOwned(int id, Object owner, BooleanSupplier livenessCheck) {
        pruneStaleSessions();
        if (maintenance || edits.contains(id) || sessions.containsKey(id)) return 0L;
        long token = nextToken.incrementAndGet();
        sessions.put(id, new SessionLease(token, owner, livenessCheck));
        return token;
    }

    /**
     * Acquires a session lease, automatically reclaiming a stale lease left behind by an abnormal exit.
     * Never preempts an active component edit, maintenance operation, or live owned session.
     */
    public static synchronized long startOrRecover(
            int id,
            Object owner,
            BooleanSupplier livenessCheck,
            BooleanSupplier hasLiveSessionProcess) {
        pruneStaleSessions();
        if (maintenance || edits.contains(id)) return 0L;
        SessionLease existing = sessions.get(id);
        if (existing != null) {
            boolean sameOwner = owner != null && existing.ownerRef != null && existing.ownerRef.get() == owner;
            boolean recoverableLegacy = !existing.hasOwnerTracking() && !checkLiveProcess(hasLiveSessionProcess);
            if (existing.isStale() || sameOwner || recoverableLegacy) {
                sessions.remove(id);
            } else {
                return 0L;
            }
        }
        long token = nextToken.incrementAndGet();
        sessions.put(id, new SessionLease(token, owner, livenessCheck));
        return token;
    }

    public static synchronized void stop(int id) {
        sessions.remove(id);
    }

    /**
     * Releases a session lease only if the supplied token matches the active holder (or token == 0L).
     * Prevents a late teardown from an older Activity from clearing a newer session's lease.
     */
    public static synchronized boolean stop(int id, long token) {
        if (token == 0L) return sessions.remove(id) != null;
        SessionLease existing = sessions.get(id);
        if (existing != null && existing.token == token) {
            sessions.remove(id);
            return true;
        }
        return false;
    }

    /**
     * Attempts to clear a stale session lock for {@code id}.
     * Returns true if no active session holds {@code id} after recovery.
     */
    public static synchronized boolean recoverStaleSession(int id, BooleanSupplier hasLiveSessionProcess) {
        pruneStaleSessions();
        SessionLease existing = sessions.get(id);
        if (existing == null) return true;
        if (!existing.hasOwnerTracking() && !checkLiveProcess(hasLiveSessionProcess)) {
            sessions.remove(id);
            return true;
        }
        return false;
    }

    public static synchronized boolean isSessionActive(int id) {
        pruneStaleSessions();
        return sessions.containsKey(id);
    }

    public static synchronized boolean isEditBusy(int id) {
        return edits.contains(id);
    }

    public static synchronized boolean isMaintenanceBusy() {
        return maintenance;
    }

    public static synchronized boolean edit(int id) {
        pruneStaleSessions();
        if (maintenance || sessions.containsKey(id) || edits.contains(id)) return false;
        edits.add(id);
        return true;
    }

    public static synchronized void edited(int id) { edits.remove(id); }

    public static synchronized boolean hasActiveSessions() {
        pruneStaleSessions();
        return !sessions.isEmpty();
    }

    public static synchronized boolean anyBusy() {
        pruneStaleSessions();
        return maintenance || !sessions.isEmpty() || !edits.isEmpty();
    }

    public static synchronized boolean maintain() {
        if (anyBusy() || transfers > 0) return false;
        maintenance = true;
        return true;
    }

    public static synchronized boolean transfer() {
        if (maintenance) return false;
        transfers++;
        return true;
    }

    public static synchronized void transferred() { if (transfers > 0) transfers--; }
    public static synchronized void maintained() { maintenance = false; }
}

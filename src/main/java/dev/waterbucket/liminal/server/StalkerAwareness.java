package dev.waterbucket.liminal.server;

/** One sample per second. No entity references survive between observations. */
final class StalkerAwareness {
    enum Phase { ROAM, LISTEN, FREEZE, STALK, PURSUE, SEARCH, WITHDRAW }
    private int age, contact, memory, respite, missed;
    private Phase phase = Phase.ROAM;

    Phase sample(boolean visible, boolean watched, boolean close, boolean heard) {
        age++;
        if (respite > 0) {
            respite--;
            return phase = Phase.WITHDRAW;
        }
        if (visible) {
            missed = 0;
            contact = Math.min(6, contact + 1);
            if (age > 4 && (phase == Phase.PURSUE || contact >= 6 || close && contact >= 2)) {
                memory = 9;
                return phase = Phase.PURSUE;
            }
            memory = 5;
            return phase = watched ? Phase.FREEZE : Phase.STALK;
        }
        // A single step behind a pillar interrupts sight, but not recognition.
        if (++missed >= 2) contact = Math.max(0, contact - 2);
        if (heard) {
            memory = Math.max(memory, 6);
            return phase = Phase.LISTEN;
        }
        if (memory > 0) {
            memory--;
            return phase = Phase.SEARCH;
        }
        return phase = Phase.ROAM;
    }

    void breakContact() {
        contact = 0;
        if (pursuing()) phase = Phase.SEARCH;
    }

    void fed() {
        memory = contact = 0;
        respite = 15;
        phase = Phase.WITHDRAW;
    }

    boolean pursuing() { return phase == Phase.PURSUE; }
}

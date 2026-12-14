package com.lumina.twinstar.menu;

/**
 * On AE2's CPU menu: the pause button of a hub job. AE2 for 1.20.1 has no pause of its own (1.21's menu has
 * {@code toggleScheduling}), so the button, its action and its state are ours.
 */
public interface SuspendMenu {
    /** Client side: asks the server to pause or resume the job. */
    void twinstar$toggleSuspended();

    /** Synced to the client: 0 = no hub job on this CPU, 1 = running, 2 = paused. */
    int twinstar$pauseState();
}

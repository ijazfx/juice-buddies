package com.trigsoft.juicebuddies;

/** Told about tips on the main thread. */
interface TipListener {
    /** The store can take a tip, at this localized price. */
    void onTipReady(String price);

    void onTipped();

    /** Paid with a slow method, such as cash; {@link #onTipped()} follows once it clears. */
    void onTipPending();
}

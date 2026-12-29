package com.trigsoft.juicebuddies;

import android.app.Activity;

/** Outside Google Play there is no billing, so the tip button never appears. */
final class TipJar {
    TipJar(Activity activity, TipListener listener) { }

    void refresh() { }

    void tip() { }

    void close() { }
}

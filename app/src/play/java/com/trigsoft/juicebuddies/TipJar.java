package com.trigsoft.juicebuddies;

import android.app.Activity;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClient.BillingResponseCode;
import com.android.billingclient.api.BillingClient.ProductType;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ConsumeParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.ProductDetails.OneTimePurchaseOfferDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import java.util.Collections;
import java.util.List;

/** One repeatable tip through Google Play. Every callback is moved to the main thread. */
final class TipJar {
    /** Must match the one-time product created in Play Console. */
    private static final String PRODUCT = "tip_1";

    private final Activity activity;
    private final TipListener listener;
    private final BillingClient client;
    private ProductDetails product;
    private boolean closed;

    TipJar(Activity activity, TipListener listener) {
        this.activity = activity;
        this.listener = listener;
        client = BillingClient.newBuilder(activity)
                .setListener((result, purchases) -> onMain(() -> {
                    if (result.getResponseCode() == BillingResponseCode.OK && purchases != null) finish(purchases);
                }))
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build();
        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult result) {
                onMain(() -> {
                    if (result.getResponseCode() != BillingResponseCode.OK) return;
                    loadProduct();
                    refresh();
                });
            }

            @Override
            public void onBillingServiceDisconnected() {
                // The library reconnects by itself on the next call.
            }
        });
    }

    private void loadProduct() {
        QueryProductDetailsParams query = QueryProductDetailsParams.newBuilder()
                .setProductList(Collections.singletonList(QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT).setProductType(ProductType.INAPP).build()))
                .build();
        client.queryProductDetailsAsync(query, (result, found) -> onMain(() -> {
            if (result.getResponseCode() != BillingResponseCode.OK || found.getProductDetailsList().isEmpty()) return;
            product = found.getProductDetailsList().get(0);
            OneTimePurchaseOfferDetails offer = offer();
            if (offer != null) listener.onTipReady(offer.getFormattedPrice());
        }));
    }

    private OneTimePurchaseOfferDetails offer() {
        List<OneTimePurchaseOfferDetails> offers = product.getOneTimePurchaseOfferDetailsList();
        return offers != null && !offers.isEmpty() ? offers.get(0) : product.getOneTimePurchaseOfferDetails();
    }

    /** Finishes tips that were interrupted or cleared while the app was closed; Google refunds unfinished ones. */
    void refresh() {
        if (closed || !client.isReady()) return;
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build(),
                (result, purchases) -> onMain(() -> {
                    if (result.getResponseCode() == BillingResponseCode.OK) finishPaid(purchases);
                }));
    }

    void tip() {
        if (closed || product == null) return;
        BillingFlowParams.ProductDetailsParams.Builder item =
                BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product);
        OneTimePurchaseOfferDetails offer = offer();
        if (offer != null && offer.getOfferToken() != null) item.setOfferToken(offer.getOfferToken());
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(item.build())).build());
    }

    private void finish(List<Purchase> purchases) {
        for (Purchase purchase : purchases) {
            if (purchase.getPurchaseState() == Purchase.PurchaseState.PENDING) listener.onTipPending();
        }
        finishPaid(purchases);
    }

    /** Consuming both confirms the tip to Google and lets the user tip again. */
    private void finishPaid(List<Purchase> purchases) {
        for (Purchase purchase : purchases) {
            if (purchase.getPurchaseState() != Purchase.PurchaseState.PURCHASED) continue;
            client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.getPurchaseToken()).build(),
                    (result, token) -> onMain(() -> {
                        if (result.getResponseCode() == BillingResponseCode.OK) listener.onTipped();
                    }));
        }
    }

    private void onMain(Runnable action) {
        activity.runOnUiThread(() -> {
            if (!closed) action.run();
        });
    }

    void close() {
        closed = true;
        client.endConnection();
    }
}

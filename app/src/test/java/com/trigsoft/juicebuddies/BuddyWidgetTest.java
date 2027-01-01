package com.trigsoft.juicebuddies;

import static org.junit.Assert.*;

import android.app.Application;
import android.app.job.JobScheduler;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.BatteryManager;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BuddyWidgetTest {
    private final Application app = RuntimeEnvironment.getApplication();

    @Test
    public void paintsEveryMood() throws Exception {
        File folder = new File("build/widget");
        folder.mkdirs();
        BuddyPainter painter = new BuddyPainter(app.getResources().getFont(R.font.digits));
        Object[][] cases = {{3, 0}, {12, 0}, {12, 1}, {64, 0}, {64, 1}, {100, 0}, {100, 1}};
        for (Object[] c : cases) {
            Bitmap bitmap = painter.paint(new Mood((int) c[0], (int) c[1]), 360);
            try (FileOutputStream out = new FileOutputStream(new File(folder, c[0] + "-" + c[1] + ".png"))) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            assertEquals(0, bitmap.getPixel(0, 0) >>> 24); // rounded corner
            assertEquals(255, bitmap.getPixel(180, 180) >>> 24);
        }
    }

    @Test
    public void showsTheBatteryAndOpensTheApp() {
        View view = BuddyWidget.views(app, new Mood(64, 1)).apply(app, new FrameLayout(app));
        assertEquals("Battery 64%, charging", view.findViewById(R.id.buddy).getContentDescription().toString());
        view.performClick();
        assertEquals(MainActivity.class.getName(),
                Shadows.shadowOf(app).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void refreshesFromTheRealBatteryAndOnlyWhileAWidgetExists() {
        JobScheduler jobs = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        BuddyWidget.refresh(app); // no widget: nothing to do, and no crash
        assertTrue(jobs.getAllPendingJobs().isEmpty());

        app.sendStickyBroadcast(new Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, 37).putExtra(BatteryManager.EXTRA_SCALE, 100));
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int id = Shadows.shadowOf(manager).createWidget(BuddyWidget.class, R.layout.widget);
        BuddyWidget.refresh(app);
        assertEquals("Battery 37%", Shadows.shadowOf(manager).getViewFor(id).findViewById(R.id.buddy)
                .getContentDescription().toString());
        assertEquals(1, jobs.getAllPendingJobs().size());

        new BuddyWidget().onDisabled(app);
        assertTrue(jobs.getAllPendingJobs().isEmpty());
    }
}

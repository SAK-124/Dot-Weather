package com.dotweather.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class WidgetWeatherJob extends JobService {
    private static final ExecutorService WORK = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private record Task(Object token, Future<?> work) {}
    private final Map<Integer, Task> tasks = new HashMap<>();

    static boolean request(Context context, int id, boolean force) {
        WeatherData data = new WeatherData(context);
        if (data.explorerMode()) return false;
        PersistableBundle extras = new PersistableBundle();
        extras.putInt("widget", id);
        extras.putBoolean("force", force);
        long city = data.widgetCity(id).id();
        extras.putLong("city", city);
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        JobInfo pending = scheduler.getPendingJob(jobId(id));
        if (pending != null && pending.getExtras().getLong("city") == city
                && (!force || pending.getExtras().getBoolean("force"))) return true;
        JobInfo.Builder job = new JobInfo.Builder(jobId(id), new ComponentName(context, WidgetWeatherJob.class))
                .setExtras(extras);
        // A manual refresh must also resolve when offline, so it can restore the saved reading.
        if (force) job.setOverrideDeadline(0);
        else job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
        return scheduler.schedule(job.build()) == JobScheduler.RESULT_SUCCESS;
    }

    static void cancel(Context context, int id) {
        context.getSystemService(JobScheduler.class).cancel(jobId(id));
    }

    static boolean pendingRefresh(Context c, int id) {
        JobInfo job = c.getSystemService(JobScheduler.class).getPendingJob(jobId(id));
        return job != null && job.getExtras().getBoolean("force");
    }

    private static int jobId(int widgetId) {
        return 20_000 + widgetId;
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        int id = params.getExtras().getInt("widget");
        if (!WeatherWidget.isActive(this, id)) return false;
        WeatherData data = new WeatherData(this);
        if (data.explorerMode()) { WeatherWidget.refreshReturned(this, id); return false; }
        WeatherData.City city = data.widgetCity(id);
        Object token = new Object();
        Future<?> work = WORK.submit(() -> {
            data.refresh(city, params.getExtras().getBoolean("force"));
            if (Thread.currentThread().isInterrupted()) return;
            main.post(() -> {
                Task current = tasks.get(id);
                if (current == null || current.token() != token) return;
                tasks.remove(id);
                if (params.getExtras().getBoolean("force") && city.equals(data.widgetCity(id))) WeatherWidget.refreshReturned(this, id);
                WeatherWidget.updateAll(this, false);
                jobFinished(params, false);
            });
        });
        tasks.put(id, new Task(token, work));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Task task = tasks.remove(params.getExtras().getInt("widget"));
        if (task != null) {
            task.work().cancel(true);
            int id = params.getExtras().getInt("widget");
            if (params.getExtras().getBoolean("force") && WeatherWidget.isActive(this,id)
                    && params.getExtras().getLong("city") == new WeatherData(this).widgetCity(id).id())
                WeatherWidget.refreshReturned(this, id);
        }
        return task != null;
    }
}

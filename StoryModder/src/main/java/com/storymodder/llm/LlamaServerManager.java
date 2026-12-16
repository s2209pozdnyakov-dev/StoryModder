package com.storymodder.llm;

import com.storymodder.Config;
import com.storymodder.StoryModder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Starts and stops a local llama.cpp "llama-server" process (bound to 127.0.0.1 only).
 * If a server already answers on the configured port it is reused and never killed by us.
 */
public class LlamaServerManager {

    public enum State { STOPPED, STARTING, READY, FAILED }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "StoryModder-llama-launcher");
        t.setDaemon(true);
        return t;
    });

    private volatile State state = State.STOPPED;
    private volatile String message = "ИИ не запущен.";
    private volatile Process process;
    private volatile boolean needsInstall;
    private boolean hookInstalled;

    public State state() {
        return state;
    }

    public boolean isReady() {
        return state == State.READY;
    }

    /** True if llama-server or the model file is missing (the player can fix this with /story install). */
    public boolean needsInstall() {
        return needsInstall;
    }

    /** Human readable status (Russian), shown to the player. */
    public String statusMessage() {
        return message;
    }

    /** Reads the config on the calling thread and starts llama-server in the background. */
    public void startAsync() {
        if (state == State.STARTING || state == State.READY) {
            return;
        }
        final String exeCfg = Config.LLAMA_SERVER_PATH.get();
        final String modelCfg = Config.MODEL_PATH.get();
        final int port = Config.PORT.get();
        final int gpuLayers = Config.GPU_LAYERS.get();
        final int ctx = Config.CONTEXT_SIZE.get();
        final int timeoutSec = Config.STARTUP_TIMEOUT_SECONDS.get();

        state = State.STARTING;
        needsInstall = false;
        message = "ИИ запускается и загружает модель, подожди немного...";
        EXECUTOR.execute(() -> startBlocking(exeCfg, modelCfg, port, gpuLayers, ctx, timeoutSec));
    }

    private void startBlocking(String exeCfg, String modelCfg, int port, int gpuLayers, int ctx, int timeoutSec) {
        try {
            Path exe = resolveExecutable(exeCfg);
            Path model = resolve(modelCfg);

            if (isHealthy(port)) {
                StoryModder.LOGGER.info("llama-server already running on port {}, reusing it", port);
                markReady();
                return;
            }
            if (!Files.isRegularFile(exe)) {
                needsInstall = true;
                fail("Не найден llama-server: " + exe + ". Введи /story install, и мод скачает всё сам.");
                return;
            }
            if (!Files.isRegularFile(model)) {
                needsInstall = true;
                fail("Не найдена модель (.gguf): " + model + ". Введи /story install, и мод скачает всё сам.");
                return;
            }

            Path log = FMLPaths.GAMEDIR.get().resolve("storymodder").resolve("llama-server.log");
            Files.createDirectories(log.getParent());

            List<String> cmd = new ArrayList<>(List.of(
                    exe.toString(),
                    "-m", model.toString(),
                    "--host", "127.0.0.1",
                    "--port", Integer.toString(port),
                    "-ngl", Integer.toString(gpuLayers),
                    "-c", Integer.toString(ctx)));
            StoryModder.LOGGER.info("Starting llama-server: {}", cmd);

            Process p = new ProcessBuilder(cmd)
                    .directory(exe.getParent().toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            process = p;
            installShutdownHook();

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSec);
            while (System.nanoTime() < deadline) {
                if (!p.isAlive()) {
                    fail("llama-server завершился (код " + p.exitValue() + "). Подробности в " + log);
                    return;
                }
                if (isHealthy(port)) {
                    markReady();
                    return;
                }
                Thread.sleep(1000);
            }
            p.destroy();
            fail("llama-server не успел загрузить модель за " + timeoutSec + " с. Подробности в " + log);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            fail("Ошибка запуска ИИ: " + e.getMessage());
        }
    }

    private void markReady() {
        state = State.READY;
        message = "ИИ готов.";
        StoryModder.LOGGER.info("llama-server is ready");
    }

    private void fail(String reason) {
        state = State.FAILED;
        message = reason;
        StoryModder.LOGGER.warn("StoryModder AI: {}", reason);
    }

    private static boolean isHealthy(int port) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/health"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            return HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public static Path resolve(String configured) {
        Path path = Paths.get(configured);
        return path.isAbsolute() ? path : FMLPaths.GAMEDIR.get().resolve(path).normalize();
    }

    public static Path resolveExecutable(String configured) {
        Path path = resolve(configured);
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        if (windows && !Files.exists(path) && !path.getFileName().toString().toLowerCase().endsWith(".exe")) {
            return path.resolveSibling(path.getFileName() + ".exe");
        }
        return path;
    }

    private synchronized void installShutdownHook() {
        if (hookInstalled) {
            return;
        }
        hookInstalled = true;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Process p = process;
            if (p != null) {
                p.destroyForcibly();
            }
        }, "StoryModder-llama-shutdown"));
    }

    /** Stops the process we started (a server that was already running is left alone). */
    public void stop() {
        Process p = process;
        process = null;
        state = State.STOPPED;
        message = "ИИ не запущен.";
        if (p != null && p.isAlive()) {
            p.destroy();
            try {
                if (!p.waitFor(3, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                }
            } catch (InterruptedException e) {
                p.destroyForcibly();
                Thread.currentThread().interrupt();
            }
        }
    }
}

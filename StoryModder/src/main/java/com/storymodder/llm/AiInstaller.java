package com.storymodder.llm;

import com.storymodder.StoryModder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads the local AI (llama.cpp program and the model file) once, on request of the player.
 * Nothing is downloaded without the /story install command; afterwards everything works offline.
 * This class does not depend on Minecraft, so it can be tested on its own.
 */
public final class AiInstaller {

    public record Settings(String runtimeUrl, String modelUrl, Path exe, Path model, boolean windows) {
    }

    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "StoryModder-installer");
        t.setDaemon(true);
        return t;
    });
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    private static final long RUNTIME_BYTES = 300L * 1024 * 1024;
    private static final long MODEL_BYTES = 3300L * 1024 * 1024;

    private AiInstaller() {
    }

    public static boolean isRunning() {
        return RUNNING.get();
    }

    /** Starts the installation in the background. say may be called from another thread. */
    public static void install(Settings settings, Consumer<String> say, Runnable onSuccess) {
        if (!RUNNING.compareAndSet(false, true)) {
            say.accept("Установка ИИ уже идёт, подожди.");
            return;
        }
        EXECUTOR.execute(() -> {
            try {
                if (run(settings, say)) {
                    onSuccess.run();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                StoryModder.LOGGER.error("AI installation failed", e);
                say.accept("Не удалось установить ИИ: " + e.getMessage() + ". Проверь интернет и попробуй /story install ещё раз.");
            } finally {
                RUNNING.set(false);
            }
        });
    }

    /** Returns true if the AI is now installed. */
    private static boolean run(Settings s, Consumer<String> say) throws IOException, InterruptedException {
        boolean needRuntime = !Files.isRegularFile(s.exe());
        boolean needModel = !Files.isRegularFile(s.model());
        if (!needRuntime && !needModel) {
            say.accept("ИИ уже установлен.");
            return true;
        }
        if (needRuntime && !s.windows()) {
            say.accept("Программу llama.cpp автоматически можно скачать только на Windows. На другой системе скачай её вручную (см. README), а модель скачаю я.");
            needRuntime = false;
        }

        Path dir = s.exe().toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Files.createDirectories(s.model().toAbsolutePath().getParent());

        long required = (needRuntime ? RUNTIME_BYTES : 0) + (needModel ? MODEL_BYTES : 0);
        FileStore store = Files.getFileStore(dir);
        if (store.getUsableSpace() < required) {
            throw new IOException("не хватает места на диске (нужно примерно " + (required / (1024 * 1024 * 1024) + 1) + " ГБ)");
        }

        if (needRuntime) {
            say.accept("Скачиваю программу для запуска ИИ (llama.cpp)...");
            Path zip = dir.resolve("llama-runtime.zip");
            download(s.runtimeUrl(), zip, "Программа", say);
            say.accept("Распаковываю...");
            extract(zip, dir);
            Files.deleteIfExists(zip);
            if (!Files.isRegularFile(s.exe())) {
                throw new IOException("в архиве нет файла " + s.exe().getFileName());
            }
        }
        if (needModel) {
            say.accept("Скачиваю модель ИИ (около 2,5 ГБ). Это займёт время, играть можно.");
            Path part = s.model().resolveSibling(s.model().getFileName() + ".part");
            download(s.modelUrl(), part, "Модель", say);
            if (!looksLikeGguf(part)) {
                Files.deleteIfExists(part);
                throw new IOException("скачанный файл не похож на модель (формат GGUF)");
            }
            Files.move(part, s.model(), StandardCopyOption.REPLACE_EXISTING);
        }
        say.accept("ИИ установлен. Запускаю его...");
        return Files.isRegularFile(s.exe()) && Files.isRegularFile(s.model());
    }

    private static void download(String url, Path target, String label, Consumer<String> say)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "StoryModder")
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IOException("сервер ответил " + response.statusCode() + " (" + URI.create(url).getHost() + ")");
        }
        long total = response.headers().firstValueAsLong("Content-Length").orElse(-1L);
        long done = 0;
        int lastStep = 0;
        byte[] buffer = new byte[1 << 16];
        try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(target)) {
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                done += n;
                if (total > 0) {
                    int step = (int) (done * 10 / total);
                    if (step > lastStep) {
                        lastStep = step;
                        say.accept(label + ": " + step * 10 + "%");
                    }
                }
            }
        }
        if (total > 0 && Files.size(target) != total) {
            throw new IOException("файл скачан не полностью");
        }
    }

    /** Unpacks a zip into dir. If everything sits in one subfolder, its content is moved up. */
    static void extract(Path zip, Path dir) throws IOException {
        Path root = dir.toAbsolutePath().normalize();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                Path out = root.resolve(entry.getName()).normalize();
                if (!out.startsWith(root)) {
                    throw new IOException("небезопасный путь в архиве: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        flatten(root);
    }

    private static void flatten(Path root) throws IOException {
        if (Files.exists(root.resolve("llama-server.exe")) || Files.exists(root.resolve("llama-server"))) {
            return;
        }
        List<Path> candidates = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root, 3)) {
            walk.filter(p -> {
                String n = p.getFileName().toString();
                return n.equals("llama-server.exe") || n.equals("llama-server");
            }).forEach(candidates::add);
        }
        if (candidates.isEmpty()) {
            return;
        }
        Path folder = candidates.get(0).getParent();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Files.move(file, root.resolve(file.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static boolean looksLikeGguf(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(4);
            return head.length == 4 && head[0] == 'G' && head[1] == 'G' && head[2] == 'U' && head[3] == 'F';
        }
    }
}

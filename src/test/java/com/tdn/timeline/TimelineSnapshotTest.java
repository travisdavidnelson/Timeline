package com.tdn.timeline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import com.tdn.timeline.util.TimelineClock;

/**
 * Compares generated timelines with stored output.
 * See src/test/resources/snapshots/README.md for instructions.
 */
@RunWith(Parameterized.class)
public class TimelineSnapshotTest {

	private static final Path SOURCE = Paths.get("src", "main", "resources");
	private static final Path SNAPSHOTS = Paths.get("src", "test", "resources", "snapshots");
	private static final Path ACTUAL = Paths.get("target", "timeline-snapshots");
	private static final String UPDATE_PROPERTY = "timeline.snapshots.update";
	private static final String UPDATE_COMMAND =
			"mvn test -Dtest=TimelineSnapshotTest -Dtimeline.snapshots.update=true";
	private static final String DIAGNOSTICS = "diagnostics.txt";
	private static final String INCOMPLETE_PROJECT = "America";
	private static final List<String> PROJECTS = Arrays.asList(
			"AncientNearEast", "AncientNearEastOld", "RomanEmpire", "WorldHistory", "YearZero");
	private static final Clock FIXED_CLOCK =
			Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC);

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();

	private final String project;

	public TimelineSnapshotTest(String project) {
		this.project = project;
	}

	@Parameterized.Parameters(name = "{0}")
	public static List<Object[]> projects() {
		List<Object[]> parameters = new ArrayList<>();
		for (String project : coveredProjects()) {
			parameters.add(new Object[] {project});
		}
		return parameters;
	}

	private static List<String> coveredProjects() {
		List<String> projects = new ArrayList<>(PROJECTS);
		projects.add(INCOMPLETE_PROJECT);
		return projects;
	}

	@BeforeClass
	public static void checkThatEveryProjectIsCovered() throws IOException {
		Set<String> expected = new TreeSet<>(coveredProjects());
		Set<String> found = new TreeSet<>();
		for (Path directory : list(SOURCE)) {
			// The history directory contains shared historical data, not a timeline project.
			if (directory.getFileName().toString().equals("history")) {
				continue;
			}
			if (Files.isDirectory(directory) && !files(directory, ".json").isEmpty()) {
				found.add(directory.getFileName().toString());
			}
		}
		assertEquals("Timeline project directories differ from the projects covered by this test",
				expected, found);
	}

	@Test
	public void generatedOutputMatchesSnapshots() throws Exception {
		boolean update = shouldUpdate();
		Path source = SOURCE.resolve(project);
		Path projectCopy = temporaryFolder.newFolder(project).toPath();
		Path snapshotDirectory = SNAPSHOTS.resolve(project);
		Path actualDirectory = ACTUAL.resolve(project);

		// Copy only inputs, so previously tracked output cannot hide a missing generated file.
		for (Path input : files(source, ".json", ".css")) {
			Files.copy(input, projectCopy.resolve(input.getFileName()));
		}

		Map<String, byte[]> generated = new TreeMap<>();
		StringBuilder diagnostics = new StringBuilder();
		StringBuilder logs = new StringBuilder();

		Locale previousLocale = Locale.getDefault();
		Locale previousDisplayLocale = Locale.getDefault(Locale.Category.DISPLAY);
		Locale previousFormatLocale = Locale.getDefault(Locale.Category.FORMAT);
		TimeZone previousTimeZone = TimeZone.getDefault();
		try {
			Locale.setDefault(Locale.US);
			TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
			try (TimelineClock.Scope ignored = TimelineClock.useClock(FIXED_CLOCK)) {
				List<Path> inputs = files(projectCopy, ".json");
				assertTrue("No JSON input found for " + project, !inputs.isEmpty());
				for (Path input : inputs) {
					GenerationLog log = generate(projectCopy, input, temporaryFolder.getRoot().toPath());
					String logText = log.fullLog();
					logs.append(logText);
					if (log.diagnostics.length() > 0) {
						diagnostics.append("=== ").append(input.getFileName()).append(" ===\n");
						diagnostics.append(log.diagnostics);
					}
				}
			}
		} finally {
			Locale.setDefault(previousLocale);
			Locale.setDefault(Locale.Category.DISPLAY, previousDisplayLocale);
			Locale.setDefault(Locale.Category.FORMAT, previousFormatLocale);
			TimeZone.setDefault(previousTimeZone);
		}

		Path outputDirectory = projectCopy.resolve("output");
		if (Files.isDirectory(outputDirectory)) {
			for (Path output : list(outputDirectory)) {
				String name = output.getFileName().toString();
				if (name.endsWith(".css")) {
					Path originalCss = source.resolve(name);
					assertTrue(project + ": generated an unexpected CSS file " + name,
							Files.isRegularFile(originalCss));
					compare(project + "/" + name,
							readGeneratedCss(originalCss), Files.readAllBytes(output), new ArrayList<String>(), true);
				} else {
					generated.put(name, Files.readAllBytes(output));
				}
			}
		}

		if (!project.equals(INCOMPLETE_PROJECT)) {
			Set<String> required = new TreeSet<>();
			for (Path input : files(projectCopy, ".json")) {
				String name = input.getFileName().toString();
				// Match TimelineBuilder's identifier for the names used by these projects.
				String id = name.substring(0, name.length() - ".json".length());
				required.add(id + ".html");
				required.add(id + ".svg");
			}
			if (!generated.keySet().equals(required)) {
				saveOutputs(actualDirectory, generated, logs.toString());
				fail(project + ": generated files differ. Expected " + required
						+ ", found " + generated.keySet() + ".\n" + diagnostics);
			}
		}

		if (diagnostics.length() > 0) {
			generated.put(DIAGNOSTICS, diagnostics.toString().getBytes(StandardCharsets.UTF_8));
		}
		saveOutputs(actualDirectory, generated, logs.toString());

		if (update) {
			Files.createDirectories(snapshotDirectory);
			for (Path old : list(snapshotDirectory)) {
				String name = old.getFileName().toString();
				if (!generated.containsKey(name)) {
					// Remove only files previously managed by this test.
					if (isSnapshotName(name)) {
						Files.delete(old);
					}
				}
			}
			for (Map.Entry<String, byte[]> entry : generated.entrySet()) {
				Files.write(snapshotDirectory.resolve(entry.getKey()), entry.getValue());
			}
		}

		List<String> failures = new ArrayList<>();
		Map<String, Path> stored = new TreeMap<>();
		if (Files.isDirectory(snapshotDirectory)) {
			for (Path file : list(snapshotDirectory)) {
				stored.put(file.getFileName().toString(), file);
			}
		}

		Set<String> names = new TreeSet<>(stored.keySet());
		names.addAll(generated.keySet());
		for (String name : names) {
			String displayName = project + "/" + name;
			if (!stored.containsKey(name)) {
				if (name.equals(DIAGNOSTICS)) {
					failures.add(displayName + ": generator reported errors:\n" + diagnostics);
				} else {
					failures.add("Missing snapshot " + SNAPSHOTS.resolve(project).resolve(name)
							+ ". To create or regenerate snapshots, run: " + UPDATE_COMMAND);
				}
			} else if (!generated.containsKey(name)) {
				failures.add(displayName + ": snapshot exists, but the generator did not produce this content");
			} else {
				compare(displayName, Files.readAllBytes(stored.get(name)), generated.get(name), failures, false);
			}
		}

		if (!failures.isEmpty()) {
			fail(String.join("\n", failures)
					+ "\nGenerated files are in " + actualDirectory
					+ ". If the change is intentional, regenerate snapshots with: " + UPDATE_COMMAND);
		}
	}

	private static boolean shouldUpdate() {
		String value = System.getProperty(UPDATE_PROPERTY);
		if (value == null || value.equals("false")) {
			return false;
		}
		if (value.equals("true")) {
			return true;
		}
		throw new IllegalArgumentException(UPDATE_PROPERTY + " must be true or false, but was: " + value);
	}

	private static GenerationLog generate(Path projectDirectory, Path input, Path temporaryRoot)
			throws IOException {
		GenerationLog log = new GenerationLog();
		PrintStream originalOut = System.out;
		PrintStream originalErr = System.err;
		LineCapture out = new LineCapture(log::onStdout);
		LineCapture err = new LineCapture(log::onStderr);
		try (PrintStream capturedOut = new PrintStream(out, true, StandardCharsets.UTF_8.name());
				PrintStream capturedErr = new PrintStream(err, true, StandardCharsets.UTF_8.name())) {
			System.setOut(capturedOut);
			System.setErr(capturedErr);
			try {
				Timeline timeline = new TimelineBuilder(projectDirectory.toFile(), input.toFile())
						.generateTimeline();
				assertNotNull("TimelineBuilder returned no timeline for " + input.getFileName()
						+ "\n" + log.fullLog(), timeline);
			} finally {
				capturedOut.flush();
				capturedErr.flush();
				out.finish();
				err.finish();
				System.setOut(originalOut);
				System.setErr(originalErr);
			}
		} finally {
			System.setOut(originalOut);
			System.setErr(originalErr);
		}
		log.normalize(temporaryRoot);
		return log;
	}

	private static byte[] readGeneratedCss(Path css) throws IOException {
		// The generator writes every CSS line followed by a newline.
		StringBuilder result = new StringBuilder();
		for (String line : Files.readAllLines(css, StandardCharsets.UTF_8)) {
			result.append(line).append('\n');
		}
		return result.toString().getBytes(StandardCharsets.UTF_8);
	}

	private static void saveOutputs(Path directory, Map<String, byte[]> generated, String logs)
			throws IOException {
		Path output = directory.resolve("output");
		Files.createDirectories(output);
		for (Path old : list(output)) {
			Files.delete(old);
		}
		for (Map.Entry<String, byte[]> entry : generated.entrySet()) {
			Files.write(output.resolve(entry.getKey()), entry.getValue());
		}
		Files.write(directory.resolve("generation.log"), logs.getBytes(StandardCharsets.UTF_8));
	}

	private static void compare(String name, byte[] expectedBytes, byte[] actualBytes,
			List<String> failures, boolean failImmediately) {
		if (Arrays.equals(expectedBytes, actualBytes)) {
			return;
		}
		List<String> expected = lines(new String(expectedBytes, StandardCharsets.UTF_8));
		List<String> actual = lines(new String(actualBytes, StandardCharsets.UTF_8));
		int line = 0;
		while (line < expected.size() && line < actual.size()
				&& expected.get(line).equals(actual.get(line))) {
			line++;
		}
		String expectedLine = line < expected.size() ? expected.get(line) : null;
		String actualLine = line < actual.size() ? actual.get(line) : null;
		String left = expectedLine == null ? "" : expectedLine;
		String right = actualLine == null ? "" : actualLine;
		int column = 0;
		while (column < left.length() && column < right.length()
				&& left.charAt(column) == right.charAt(column)) {
			column++;
		}
		String message = name + ": first difference at line " + (line + 1)
				+ ", column " + (column + 1)
				+ "\n  expected: " + excerpt(expectedLine, column)
				+ "\n  actual:   " + excerpt(actualLine, column);
		if (failImmediately) {
			fail(message);
		}
		failures.add(message);
	}

	/** Splits text into lines while retaining line endings, so the comparison remains exact. */
	private static List<String> lines(String text) {
		List<String> result = new ArrayList<>();
		int start = 0;
		while (start < text.length()) {
			int end = text.indexOf('\n', start);
			int next = end < 0 ? text.length() : end + 1;
			result.add(text.substring(start, next));
			start = next;
		}
		return result;
	}

	private static String excerpt(String line, int column) {
		if (line == null) {
			return "<end of file>";
		}
		int start = Math.max(0, column - 60);
		int end = Math.min(line.length(), column + 100);
		String excerpt = line.substring(start, end)
				.replace("\\", "\\\\")
				.replace("\r", "\\r")
				.replace("\n", "\\n")
				.replace("\t", "\\t");
		return (start > 0 ? "..." : "") + excerpt + (end < line.length() ? "..." : "");
	}

	private static boolean isSnapshotName(String name) {
		return name.endsWith(".svg") || name.endsWith(".html") || name.equals(DIAGNOSTICS);
	}

	private static List<Path> files(Path directory, String... extensions) throws IOException {
		return list(directory).stream()
				.filter(Files::isRegularFile)
				.filter(path -> Arrays.stream(extensions)
						.anyMatch(extension -> path.getFileName().toString().endsWith(extension)))
				.collect(Collectors.toList());
	}

	private static List<Path> list(Path directory) throws IOException {
		try (Stream<Path> stream = Files.list(directory)) {
			List<Path> result = stream.sorted().collect(Collectors.toList());
			return Collections.unmodifiableList(result);
		}
	}

	/** Collects console output and summarizes errors, including those the generator catches. */
	private static final class GenerationLog {
		private final StringBuilder stdout = new StringBuilder();
		private final StringBuilder stderr = new StringBuilder();
		private final StringBuilder diagnostics = new StringBuilder();
		private String channel;
		private String resource;
		private String dynasty;
		private String person;
		private String background;
		private boolean inErrorGroup;
		private boolean recordedFrame;

		private void onStdout(String line) {
			stdout.append(line).append('\n');
			// Subsequent generation progress separates independent diagnostic groups.
			inErrorGroup = false;
			String text = line.trim();
			if (text.startsWith("adding channel ")) {
				channel = text.substring("adding channel ".length());
				resource = null;
				dynasty = null;
				person = null;
				background = null;
			} else if (text.startsWith("processing resource ")) {
				resource = text.substring("processing resource ".length());
				dynasty = null;
				person = null;
				background = null;
			} else if (text.startsWith("adding dynasty ")) {
				dynasty = text.substring("adding dynasty ".length());
				person = null;
			} else if (text.startsWith("adding lifetime ")) {
				person = text.substring("adding lifetime ".length());
			} else if (text.startsWith("adding backgroundEvent ")) {
				background = text.substring("adding backgroundEvent ".length());
			}
		}

		private void onStderr(String line) {
			stderr.append(line).append('\n');
			String text = line.trim();
			if (text.startsWith("at ")) {
				if (!recordedFrame && text.startsWith("at com.tdn.")) {
					int location = text.indexOf('(');
					diagnostics.append("  ")
							.append(location < 0 ? text : text.substring(0, location))
							.append('\n');
					recordedFrame = true;
				}
				return;
			}
			if (text.matches("\\.\\.\\. \\d+ more")) {
				return;
			}

			boolean startsGroup = !inErrorGroup
					|| text.startsWith("Caught exception processing channel ")
					|| text.startsWith("No height for importance ")
					|| text.startsWith("No y offset for importance ")
					|| text.startsWith("No x offset for importance ");
			if (startsGroup) {
				List<String> context = new ArrayList<>();
				addContext(context, "channel", channel);
				addContext(context, "resource", resource == null ? null : "history/" + resource + ".json");
				addContext(context, "dynasty", dynasty);
				addContext(context, "last person", person);
				addContext(context, "last background event", background);
				if (!context.isEmpty()) {
					diagnostics.append(String.join("; ", context)).append('\n');
				}
				inErrorGroup = true;
			}
			diagnostics.append(line).append('\n');
			if (startsGroup || text.startsWith("Caused by:")) {
				recordedFrame = false;
			}
		}

		private static void addContext(List<String> context, String label, String value) {
			if (value != null) {
				context.add(label + "=" + value);
			}
		}

		private void normalize(Path temporaryRoot) throws IOException {
			normalize(stdout, temporaryRoot);
			normalize(stderr, temporaryRoot);
			normalize(diagnostics, temporaryRoot);
		}

		private static void normalize(StringBuilder text, Path temporaryRoot) throws IOException {
			String value = text.toString();
			value = value.replace(temporaryRoot.toRealPath().toString(), "<temporary>");
			value = value.replace(temporaryRoot.toAbsolutePath().toString(), "<temporary>");
			value = value.replaceAll(
					"(\\b(?:[\\w$]+\\.)+[\\w$]+)@[0-9a-fA-F]+\\b", "$1");
			text.setLength(0);
			text.append(value);
		}

		private String fullLog() {
			return stdout.toString() + "\n=== stderr ===\n" + stderr.toString();
		}
	}

	/** Emits complete lines as they are written, preserving the ordering of stdout and stderr. */
	private static final class LineCapture extends OutputStream {
		private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		private final Consumer<String> consumer;

		private LineCapture(Consumer<String> consumer) {
			this.consumer = consumer;
		}

		@Override
		public synchronized void write(int value) {
			if (value == '\n') {
				emit();
			} else {
				buffer.write(value);
			}
		}

		@Override
		public synchronized void write(byte[] bytes, int offset, int length) {
			for (int i = offset; i < offset + length; i++) {
				write(bytes[i]);
			}
		}

		private synchronized void finish() {
			if (buffer.size() > 0) {
				emit();
			}
		}

		private void emit() {
			String line = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
			buffer.reset();
			if (line.endsWith("\r")) {
				line = line.substring(0, line.length() - 1);
			}
			consumer.accept(line);
		}
	}
}

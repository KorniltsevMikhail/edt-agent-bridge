// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.infobase;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Inspects and mutates EDT's native incremental infobase synchronization queue
 * ({@code ISynchronizationDataStore.getUrisToLoad()}) by project-relative file paths
 * or explicit EMF URIs.
 */
public final class EdtInfobaseQueueService {

    public static final String STATE_SYNCHRONIZED = "SYNCHRONIZED"; //$NON-NLS-1$
    public static final String STATE_UNSYNCHRONIZED = "UNSYNCHRONIZED"; //$NON-NLS-1$
    public static final String STATE_NOT_CONNECTED = "NOT_CONNECTED"; //$NON-NLS-1$
    public static final String STATE_SYNCHRONIZING = "SYNCHRONIZING"; //$NON-NLS-1$
    public static final String STATE_MERGING = "MERGING"; //$NON-NLS-1$

    public static final String EQUALITY_EQUAL = "EQUAL"; //$NON-NLS-1$

    public record QueueItem(String uri, String fqn, String path) {
        public Map<String, Object> toMap() {
            var out = new LinkedHashMap<String, Object>();
            out.put("uri", uri); //$NON-NLS-1$
            out.put("fqn", fqn == null ? "" : fqn); //$NON-NLS-1$ //$NON-NLS-2$
            out.put("path", path == null ? "" : path); //$NON-NLS-1$ //$NON-NLS-2$
            return out;
        }
    }

    public record QueueSnapshot(
            String project,
            String baseUuid,
            String baseName,
            String synchronizationState,
            String equalityState,
            String strategyId,
            List<QueueItem> items) {
    }

    public record FileResolution(
            String inputPath,
            String normalizedPath,
            boolean exists,
            List<String> uris,
            String reason) {
    }

    public interface Gateway {
        QueueSnapshot inspect(String project, String baseUuid) throws Exception;

        void refreshFiles(String project, List<String> normalizedPaths) throws Exception;

        List<FileResolution> resolveFiles(
                String project, List<String> normalizedPaths, boolean forAdd, boolean deleted) throws Exception;

        void addUris(String project, String baseUuid, Collection<String> uris) throws Exception;

        void removeUris(String project, String baseUuid, Collection<String> uris) throws Exception;

        void clearUris(String project, String baseUuid) throws Exception;

        boolean refreshApplicationsView(String project);
    }

    private static final Object QUEUE_LOCK = new Object();

    private final Gateway gateway;

    public EdtInfobaseQueueService() {
        this(new NativeInfobaseQueueGateway());
    }

    public EdtInfobaseQueueService(Gateway gateway) {
        this.gateway = Objects.requireNonNull(gateway, "gateway"); //$NON-NLS-1$
    }

    public Map<String, Object> list(Map<String, Object> args) throws Exception {
        String project = requireString(args, "project"); //$NON-NLS-1$
        String baseUuid = optionalUuid(args, "base_uuid"); //$NON-NLS-1$
        QueueSnapshot snapshot;
        synchronized (QUEUE_LOCK) {
            snapshot = gateway.inspect(project, baseUuid);
        }
        return buildSnapshotPayload("listed", snapshot); //$NON-NLS-1$
    }

    public Map<String, Object> add(Map<String, Object> args) throws Exception {
        String project = requireString(args, "project"); //$NON-NLS-1$
        String baseUuid = optionalUuid(args, "base_uuid"); //$NON-NLS-1$
        List<String> normalizedPaths = requireNormalizedFiles(args, "files"); //$NON-NLS-1$
        boolean refresh = optionalBoolean(args, "refresh", true); //$NON-NLS-1$
        boolean deleted = optionalBoolean(args, "deleted", false); //$NON-NLS-1$

        synchronized (QUEUE_LOCK) {
            QueueSnapshot before = gateway.inspect(project, baseUuid);
            requireMutableState(before);

            Set<String> beforeUris = collectUris(before);
            if (refresh && !deleted) {
                gateway.refreshFiles(project, normalizedPaths);
            }

            List<FileResolution> resolutions = gateway.resolveFiles(project, normalizedPaths, true, deleted);

            Set<String> allResolved = new LinkedHashSet<>();
            Set<String> addedUris = new LinkedHashSet<>();
            Set<String> alreadyQueuedUris = new LinkedHashSet<>();
            List<Map<String, Object>> unresolvedFiles = new ArrayList<>();
            List<Map<String, Object>> fileReports = new ArrayList<>();

            for (FileResolution res : resolutions) {
                List<String> uris = res.uris() == null ? List.of() : res.uris();
                if (uris.isEmpty()) {
                    var unresolved = new LinkedHashMap<String, Object>();
                    unresolved.put("path", res.normalizedPath()); //$NON-NLS-1$
                    unresolved.put("exists", res.exists()); //$NON-NLS-1$
                    unresolved.put("reason", nonBlank(res.reason(), "no_exportable_object")); //$NON-NLS-1$ //$NON-NLS-2$
                    unresolvedFiles.add(unresolved);

                    var report = new LinkedHashMap<String, Object>();
                    report.put("path", res.normalizedPath()); //$NON-NLS-1$
                    report.put("status", "unresolved"); //$NON-NLS-1$ //$NON-NLS-2$
                    report.put("exists", res.exists()); //$NON-NLS-1$
                    report.put("uris", List.of()); //$NON-NLS-1$
                    report.put("reason", nonBlank(res.reason(), "no_exportable_object")); //$NON-NLS-1$ //$NON-NLS-2$
                    fileReports.add(report);
                    continue;
                }

                boolean hasNew = false;
                for (String uri : uris) {
                    if (uri == null || uri.isBlank()) {
                        continue;
                    }
                    allResolved.add(uri);
                    if (beforeUris.contains(uri)) {
                        alreadyQueuedUris.add(uri);
                    } else {
                        addedUris.add(uri);
                        hasNew = true;
                    }
                }
                var report = new LinkedHashMap<String, Object>();
                report.put("path", res.normalizedPath()); //$NON-NLS-1$
                report.put("status", hasNew ? "added" : "already_queued"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                report.put("exists", res.exists()); //$NON-NLS-1$
                report.put("uris", List.copyOf(uris)); //$NON-NLS-1$
                fileReports.add(report);
            }

            if (allResolved.isEmpty()) {
                throw new IllegalArgumentException(
                        "NO_EXPORTABLE_OBJECTS: none of the specified files resolved to an exportable EDT object: " //$NON-NLS-1$
                                + String.join(", ", normalizedPaths)); //$NON-NLS-1$
            }

            boolean uiRefreshed = false;
            if (!addedUris.isEmpty()) {
                gateway.addUris(project, before.baseUuid(), addedUris);
                uiRefreshed = gateway.refreshApplicationsView(project);
            }

            QueueSnapshot after = gateway.inspect(project, before.baseUuid());
            var out = buildSnapshotPayload(addedUris.isEmpty() ? "unchanged" : "added", after); //$NON-NLS-1$ //$NON-NLS-2$
            out.put("added_count", addedUris.size()); //$NON-NLS-1$
            out.put("already_queued_count", alreadyQueuedUris.size()); //$NON-NLS-1$
            out.put("unresolved_count", unresolvedFiles.size()); //$NON-NLS-1$
            out.put("added_uris", List.copyOf(addedUris)); //$NON-NLS-1$
            out.put("already_queued_uris", List.copyOf(alreadyQueuedUris)); //$NON-NLS-1$
            out.put("unresolved_files", unresolvedFiles); //$NON-NLS-1$
            out.put("files", fileReports); //$NON-NLS-1$
            out.put("ui_refreshed", uiRefreshed); //$NON-NLS-1$
            return out;
        }
    }

    public Map<String, Object> remove(Map<String, Object> args) throws Exception {
        String project = requireString(args, "project"); //$NON-NLS-1$
        String baseUuid = optionalUuid(args, "base_uuid"); //$NON-NLS-1$
        List<String> normalizedPaths = optionalNormalizedFiles(args, "files"); //$NON-NLS-1$
        List<String> explicitUris = optionalUriList(args, "uris"); //$NON-NLS-1$
        if (normalizedPaths.isEmpty() && explicitUris.isEmpty()) {
            throw new IllegalArgumentException(
                    "Provide a non-empty 'files' or 'uris' list for action=remove"); //$NON-NLS-1$
        }

        synchronized (QUEUE_LOCK) {
            QueueSnapshot before = gateway.inspect(project, baseUuid);
            requireMutableState(before);

            Set<String> beforeUris = collectUris(before);
            Map<String, List<String>> queuedUrisByPath = indexQueuedUrisByPath(before);

            Set<String> candidateUris = new LinkedHashSet<>();
            Set<String> removedUris = new LinkedHashSet<>();
            Set<String> notQueuedUris = new LinkedHashSet<>();
            List<Map<String, Object>> unresolvedFiles = new ArrayList<>();
            List<Map<String, Object>> fileReports = new ArrayList<>();

            if (!normalizedPaths.isEmpty()) {
                List<FileResolution> resolutions = gateway.resolveFiles(project, normalizedPaths, false, false);
                for (FileResolution res : resolutions) {
                    Set<String> fileUris = new LinkedHashSet<>();
                    if (res.uris() != null) {
                        for (String u : res.uris()) {
                            if (u != null && !u.isBlank()) {
                                fileUris.add(u);
                            }
                        }
                    }
                    List<String> matchedByPath = queuedUrisByPath.get(res.normalizedPath());
                    if (matchedByPath != null) {
                        fileUris.addAll(matchedByPath);
                    }

                    if (fileUris.isEmpty()) {
                        var unresolved = new LinkedHashMap<String, Object>();
                        unresolved.put("path", res.normalizedPath()); //$NON-NLS-1$
                        unresolved.put("exists", res.exists()); //$NON-NLS-1$
                        unresolved.put("reason", nonBlank(res.reason(), "no_exportable_object")); //$NON-NLS-1$ //$NON-NLS-2$
                        unresolvedFiles.add(unresolved);

                        var report = new LinkedHashMap<String, Object>();
                        report.put("path", res.normalizedPath()); //$NON-NLS-1$
                        report.put("status", "unresolved"); //$NON-NLS-1$ //$NON-NLS-2$
                        report.put("exists", res.exists()); //$NON-NLS-1$
                        report.put("uris", List.of()); //$NON-NLS-1$
                        report.put("reason", nonBlank(res.reason(), "no_exportable_object")); //$NON-NLS-1$ //$NON-NLS-2$
                        fileReports.add(report);
                        continue;
                    }

                    boolean anyRemoved = false;
                    for (String uri : fileUris) {
                        candidateUris.add(uri);
                        if (beforeUris.contains(uri)) {
                            removedUris.add(uri);
                            anyRemoved = true;
                        } else {
                            notQueuedUris.add(uri);
                        }
                    }

                    var report = new LinkedHashMap<String, Object>();
                    report.put("path", res.normalizedPath()); //$NON-NLS-1$
                    report.put("status", anyRemoved ? "removed" : "not_queued"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                    report.put("exists", res.exists()); //$NON-NLS-1$
                    report.put("uris", List.copyOf(fileUris)); //$NON-NLS-1$
                    fileReports.add(report);
                }
            }

            for (String uri : explicitUris) {
                candidateUris.add(uri);
                if (beforeUris.contains(uri)) {
                    removedUris.add(uri);
                } else {
                    notQueuedUris.add(uri);
                }
            }

            if (candidateUris.isEmpty()) {
                throw new IllegalArgumentException(
                        "NO_EXPORTABLE_OBJECTS: none of the specified files resolved to an exportable EDT object: " //$NON-NLS-1$
                                + String.join(", ", normalizedPaths)); //$NON-NLS-1$
            }

            boolean uiRefreshed = false;
            if (!removedUris.isEmpty()) {
                gateway.removeUris(project, before.baseUuid(), removedUris);
                uiRefreshed = gateway.refreshApplicationsView(project);
            }

            QueueSnapshot after = gateway.inspect(project, before.baseUuid());
            var out = buildSnapshotPayload(removedUris.isEmpty() ? "unchanged" : "removed", after); //$NON-NLS-1$ //$NON-NLS-2$
            out.put("removed_count", removedUris.size()); //$NON-NLS-1$
            out.put("not_queued_count", notQueuedUris.size()); //$NON-NLS-1$
            out.put("unresolved_count", unresolvedFiles.size()); //$NON-NLS-1$
            out.put("removed_uris", List.copyOf(removedUris)); //$NON-NLS-1$
            out.put("not_queued_uris", List.copyOf(notQueuedUris)); //$NON-NLS-1$
            out.put("unresolved_files", unresolvedFiles); //$NON-NLS-1$
            out.put("files", fileReports); //$NON-NLS-1$
            out.put("ui_refreshed", uiRefreshed); //$NON-NLS-1$
            return out;
        }
    }

    public Map<String, Object> clear(Map<String, Object> args) throws Exception {
        String project = requireString(args, "project"); //$NON-NLS-1$
        String baseUuid = optionalUuid(args, "base_uuid"); //$NON-NLS-1$

        synchronized (QUEUE_LOCK) {
            QueueSnapshot before = gateway.inspect(project, baseUuid);
            requireMutableState(before);

            List<String> clearedUris = List.copyOf(collectUris(before));
            boolean uiRefreshed = false;
            if (!clearedUris.isEmpty()) {
                gateway.clearUris(project, before.baseUuid());
                uiRefreshed = gateway.refreshApplicationsView(project);
            }

            QueueSnapshot after = gateway.inspect(project, before.baseUuid());
            var out = buildSnapshotPayload(clearedUris.isEmpty() ? "unchanged" : "cleared", after); //$NON-NLS-1$ //$NON-NLS-2$
            out.put("cleared_count", clearedUris.size()); //$NON-NLS-1$
            out.put("cleared_uris", clearedUris); //$NON-NLS-1$
            out.put("ui_refreshed", uiRefreshed); //$NON-NLS-1$
            return out;
        }
    }

    static String normalizeProjectRelativePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new IllegalArgumentException("File path must not be blank"); //$NON-NLS-1$
        }
        String normalized = rawPath.trim().replace('\\', '/');
        if (normalized.matches("^[A-Za-z]:/.*") || normalized.matches("^[A-Za-z]:$")) { //$NON-NLS-1$ //$NON-NLS-2$
            throw new IllegalArgumentException(
                    "File path must be project-relative, not absolute: " + rawPath); //$NON-NLS-1$
        }
        while (normalized.startsWith("./")) { //$NON-NLS-1$
            normalized = normalized.substring(2);
        }
        while (normalized.startsWith("/")) { //$NON-NLS-1$
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) { //$NON-NLS-1$
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("File path must not be empty: " + rawPath); //$NON-NLS-1$
        }
        String[] segments = normalized.split("/"); //$NON-NLS-1$
        List<String> clean = new ArrayList<>(segments.length);
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment)) { //$NON-NLS-1$
                continue;
            }
            if ("..".equals(segment)) { //$NON-NLS-1$
                throw new IllegalArgumentException("Path traversal ('..') is not allowed: " + rawPath); //$NON-NLS-1$
            }
            clean.add(segment);
        }
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("File path must not be empty: " + rawPath); //$NON-NLS-1$
        }
        return String.join("/", clean); //$NON-NLS-1$
    }

    private static void requireMutableState(QueueSnapshot snapshot) {
        String state = snapshot.synchronizationState();
        if (STATE_NOT_CONNECTED.equals(state)) {
            throw new IllegalStateException(
                    "INFOBASE_NOT_CONNECTED: infobase '" + snapshot.baseName() //$NON-NLS-1$
                            + "' (" + snapshot.baseUuid() + ") is not connected to EDT synchronization"); //$NON-NLS-1$ //$NON-NLS-2$
        }
        if (STATE_UNSYNCHRONIZED.equals(state)) {
            throw new IllegalStateException(
                    "INFOBASE_UNSYNCHRONIZED: infobase '" + snapshot.baseName() //$NON-NLS-1$
                            + "' (" + snapshot.baseUuid() //$NON-NLS-1$
                            + ") requires a full reload or synchronized context before incremental queue changes"); //$NON-NLS-1$
        }
        if (STATE_SYNCHRONIZING.equals(state) || STATE_MERGING.equals(state)) {
            throw new IllegalStateException(
                    "INFOBASE_BUSY: cannot modify incremental queue while synchronization_state is " + state); //$NON-NLS-1$
        }
    }

    private static Map<String, Object> buildSnapshotPayload(String state, QueueSnapshot snapshot) {
        List<QueueItem> items = snapshot.items() == null ? List.of() : snapshot.items();
        List<Map<String, Object>> itemMaps = new ArrayList<>(items.size());
        for (QueueItem item : items) {
            itemMaps.add(item.toMap());
        }
        var out = new LinkedHashMap<String, Object>();
        out.put("state", state); //$NON-NLS-1$
        out.put("project", snapshot.project()); //$NON-NLS-1$
        out.put("base_uuid", snapshot.baseUuid()); //$NON-NLS-1$
        out.put("base_name", snapshot.baseName() == null ? "" : snapshot.baseName()); //$NON-NLS-1$ //$NON-NLS-2$
        out.put("synchronization_state", snapshot.synchronizationState()); //$NON-NLS-1$
        out.put("equality", snapshot.equalityState()); //$NON-NLS-1$
        out.put("configuration_synchronized", EQUALITY_EQUAL.equals(snapshot.equalityState())); //$NON-NLS-1$
        out.put("strategy_id", snapshot.strategyId() == null ? "" : snapshot.strategyId()); //$NON-NLS-1$ //$NON-NLS-2$
        out.put("queued_count", items.size()); //$NON-NLS-1$
        out.put("items", itemMaps); //$NON-NLS-1$
        return out;
    }

    private static Set<String> collectUris(QueueSnapshot snapshot) {
        Set<String> uris = new LinkedHashSet<>();
        if (snapshot.items() != null) {
            for (QueueItem item : snapshot.items()) {
                if (item != null && item.uri() != null && !item.uri().isBlank()) {
                    uris.add(item.uri());
                }
            }
        }
        return uris;
    }

    private static Map<String, List<String>> indexQueuedUrisByPath(QueueSnapshot snapshot) {
        Map<String, List<String>> byPath = new LinkedHashMap<>();
        if (snapshot.items() == null) {
            return byPath;
        }
        for (QueueItem item : snapshot.items()) {
            if (item == null || item.path() == null || item.path().isBlank() || item.uri() == null) {
                continue;
            }
            String normalized;
            try {
                normalized = normalizeProjectRelativePath(item.path());
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            byPath.computeIfAbsent(normalized, k -> new ArrayList<>()).add(item.uri());
        }
        return byPath;
    }

    private static List<String> requireNormalizedFiles(Map<String, Object> args, String key) {
        List<String> files = optionalNormalizedFiles(args, key);
        if (files.isEmpty()) {
            throw new IllegalArgumentException("Required non-empty array parameter: " + key); //$NON-NLS-1$
        }
        return files;
    }

    private static List<String> optionalNormalizedFiles(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof Collection<?> rawList)) {
            throw new IllegalArgumentException("Parameter '" + key + "' must be an array of strings"); //$NON-NLS-1$ //$NON-NLS-2$
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (Object elem : rawList) {
            if (!(elem instanceof String s)) {
                throw new IllegalArgumentException("Parameter '" + key + "' entries must be strings"); //$NON-NLS-1$ //$NON-NLS-2$
            }
            normalized.add(normalizeProjectRelativePath(s));
        }
        return List.copyOf(normalized);
    }

    private static List<String> optionalUriList(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof Collection<?> rawList)) {
            throw new IllegalArgumentException("Parameter '" + key + "' must be an array of strings"); //$NON-NLS-1$ //$NON-NLS-2$
        }
        Set<String> uris = new LinkedHashSet<>();
        for (Object elem : rawList) {
            if (!(elem instanceof String s) || s.isBlank()) {
                throw new IllegalArgumentException("Parameter '" + key + "' entries must be non-blank strings"); //$NON-NLS-1$ //$NON-NLS-2$
            }
            uris.add(s.trim());
        }
        return List.copyOf(uris);
    }

    private static String requireString(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (!(value instanceof String s) || s.isBlank()) {
            throw new IllegalArgumentException("Required parameter missing: " + key); //$NON-NLS-1$
        }
        return s.trim();
    }

    private static String optionalUuid(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String s)) {
            throw new IllegalArgumentException("Parameter '" + key + "' must be a string"); //$NON-NLS-1$ //$NON-NLS-2$
        }
        String trimmed = s.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(trimmed).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid UUID for '" + key + "': " + trimmed); //$NON-NLS-1$ //$NON-NLS-2$
        }
    }

    private static boolean optionalBoolean(Map<String, Object> args, String key, boolean defaultValue) {
        Object value = args.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        throw new IllegalArgumentException("Parameter '" + key + "' must be boolean"); //$NON-NLS-1$ //$NON-NLS-2$
    }

    private static String nonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}

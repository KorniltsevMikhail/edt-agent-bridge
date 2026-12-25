// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.tools.development;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import com.codepilot1c.core.edt.infobase.EdtInfobaseQueueService;
import com.codepilot1c.core.tools.AbstractTool;
import com.codepilot1c.core.tools.ToolMeta;
import com.codepilot1c.core.tools.ToolParameters;
import com.codepilot1c.core.tools.ToolResult;
import com.google.gson.Gson;

@ToolMeta(name = "edt_infobase_queue", category = "workspace", mutating = true, tags = { "workspace", "edt" })
public final class EdtInfobaseQueueTool extends AbstractTool {

    private static final Set<String> LIST_FIELDS = Set.of("action", "project", "base_uuid"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
    private static final Set<String> ADD_FIELDS = Set.of(
            "action", "project", "files", "base_uuid", "refresh", "deleted"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
    private static final Set<String> REMOVE_FIELDS = Set.of(
            "action", "project", "files", "uris", "base_uuid"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
    private static final Set<String> CLEAR_FIELDS = Set.of("action", "project", "base_uuid"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

    private final EdtInfobaseQueueService service;

    public EdtInfobaseQueueTool() {
        this(new EdtInfobaseQueueService());
    }

    public EdtInfobaseQueueTool(EdtInfobaseQueueService service) {
        this.service = service;
    }

    @Override
    public String getDescription() {
        return "Inspect and manage EDT's native incremental infobase update queue (urisToLoad) by project-relative files. " //$NON-NLS-1$
                + "action=list shows synchronization/equality state and all objects currently queued for incremental update. " //$NON-NLS-1$
                + "action=add resolves project-relative files through EDT's ExportableObjectExtractor (refreshing workspace/BM " //$NON-NLS-1$
                + "model first when refresh=true, default) and registers them in the bound infobase's incremental update queue; " //$NON-NLS-1$
                + "set deleted=true for removed child Form/Command/Template files. " //$NON-NLS-1$
                + "action=remove unregisters specific project-relative files and/or exact EMF uris from the queue (restoring EQUAL " //$NON-NLS-1$
                + "when the queue becomes empty). " //$NON-NLS-1$
                + "action=clear empties the entire incremental update queue. " //$NON-NLS-1$
                + "Mutating actions require a connected, synchronized infobase (never bypasses UNSYNCHRONIZED full-reload state)."; //$NON-NLS-1$
    }

    @Override
    public String getParameterSchema() {
        return """
                {"type":"object","additionalProperties":false,"required":["action","project"],"properties":{"action":{"type":"string","enum":["list","add","remove","clear"]},"project":{"type":"string"},"files":{"type":"array","items":{"type":"string"},"description":"Project-relative file paths (e.g. src/CommonModules/MyMod/Module.bsl) for action=add or action=remove"},"uris":{"type":"array","items":{"type":"string"},"description":"Optional exact EMF URI strings (from action=list) for action=remove"},"base_uuid":{"type":"string","description":"Optional target infobase UUID; defaults to the project's primary bound infobase"},"refresh":{"type":"boolean","default":true,"description":"Refresh files and await BM model sync before resolving objects in action=add"},"deleted":{"type":"boolean","default":false,"description":"Treat files as deleted when resolving parent update URIs in action=add"}}}
                """;
    }

    @Override
    protected CompletableFuture<ToolResult> doExecute(ToolParameters p) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Map<String, Object> raw = p.getRaw();
                String action = p.requireString("action"); //$NON-NLS-1$
                Gson json = new Gson();
                return switch (action) {
                    case "list" -> { //$NON-NLS-1$
                        validateAllowedFields(raw, LIST_FIELDS, action);
                        yield ToolResult.success(json.toJson(service.list(raw)));
                    }
                    case "add" -> { //$NON-NLS-1$
                        validateAllowedFields(raw, ADD_FIELDS, action);
                        yield ToolResult.success(json.toJson(service.add(raw)));
                    }
                    case "remove" -> { //$NON-NLS-1$
                        validateAllowedFields(raw, REMOVE_FIELDS, action);
                        yield ToolResult.success(json.toJson(service.remove(raw)));
                    }
                    case "clear" -> { //$NON-NLS-1$
                        validateAllowedFields(raw, CLEAR_FIELDS, action);
                        yield ToolResult.success(json.toJson(service.clear(raw)));
                    }
                    default -> ToolResult.failure("edt_infobase_queue: unknown action: " + action); //$NON-NLS-1$
                };
            } catch (Exception e) {
                return ToolResult.failure("edt_infobase_queue: " + e.getMessage()); //$NON-NLS-1$
            }
        });
    }

    private static void validateAllowedFields(Map<String, Object> raw, Set<String> allowed, String action) {
        for (String key : raw.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException(
                        "Field '" + key + "' does not apply to action=" + action); //$NON-NLS-1$ //$NON-NLS-2$
            }
        }
    }
}

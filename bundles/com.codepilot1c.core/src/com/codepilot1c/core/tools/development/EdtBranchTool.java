// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.tools.development;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import com.codepilot1c.core.edt.infobase.EdtBranchService;
import com.codepilot1c.core.tools.AbstractTool;
import com.codepilot1c.core.tools.ToolMeta;
import com.codepilot1c.core.tools.ToolParameters;
import com.codepilot1c.core.tools.ToolResult;
import com.google.gson.Gson;

@ToolMeta(name = "edt_branch", category = "workspace", mutating = true, tags = { "workspace", "edt" })
public final class EdtBranchTool extends AbstractTool {

    private static final Set<String> STATUS_FIELDS = Set.of("action", "project"); //$NON-NLS-1$ //$NON-NLS-2$
    private static final Set<String> CREATE_FIELDS = Set.of(
            "action", "project", "branch", "source_branch", "checkout", "inherit_infobase", "allow_dirty"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$ //$NON-NLS-7$
    private static final Set<String> LINK_FIELDS = Set.of(
            "action", "project", "source_branch", "target_branch", "force"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$

    private final EdtBranchService service;

    public EdtBranchTool() {
        this(new EdtBranchService());
    }

    public EdtBranchTool(EdtBranchService service) {
        this.service = service;
    }

    @Override
    public String getDescription() {
        return "Manage Git branches through native EDT infobase association contexts so creating or repairing a branch " //$NON-NLS-1$
                + "keeps the linked application and incremental synchronization state (ConfigDumpInfo.xml) without a full reload. " //$NON-NLS-1$
                + "action=status inspects current branch, resolved .references context, bound infobase and known associated branches. " //$NON-NLS-1$
                + "action=create creates a new local branch from source_branch (defaults to current branch), registers its EDT " //$NON-NLS-1$
                + "context reference BEFORE checkout (when inherit_infobase=true, default) and optionally checks it out (checkout=true, default). " //$NON-NLS-1$
                + "action=link_context repairs a branch already created outside EDT (e.g. git checkout -b) by linking target_branch " //$NON-NLS-1$
                + "(defaults to current branch) to source_branch's canonical association context and refreshing EDT Applications view."; //$NON-NLS-1$
    }

    @Override
    public String getParameterSchema() {
        return """
                {"type":"object","additionalProperties":false,"required":["action","project"],"properties":{"action":{"type":"string","enum":["status","create","link_context"]},"project":{"type":"string"},"branch":{"type":"string","description":"New branch name for action=create (short name or refs/heads/...)"},"source_branch":{"type":"string","description":"Base branch whose commit and/or EDT infobase context to inherit (defaults to current branch for create; required for link_context)"},"target_branch":{"type":"string","description":"Branch to repair for action=link_context (defaults to current branch)"},"checkout":{"type":"boolean","default":true},"inherit_infobase":{"type":"boolean","default":true},"allow_dirty":{"type":"boolean","default":false},"force":{"type":"boolean","default":false}}}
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
                    case "status" -> { //$NON-NLS-1$
                        validateAllowedFields(raw, STATUS_FIELDS, action);
                        yield ToolResult.success(json.toJson(service.status(raw)));
                    }
                    case "create" -> { //$NON-NLS-1$
                        validateAllowedFields(raw, CREATE_FIELDS, action);
                        yield ToolResult.success(json.toJson(service.create(raw)));
                    }
                    case "link_context" -> { //$NON-NLS-1$
                        validateAllowedFields(raw, LINK_FIELDS, action);
                        yield ToolResult.success(json.toJson(service.linkContext(raw)));
                    }
                    default -> ToolResult.failure("edt_branch: unknown action: " + action); //$NON-NLS-1$
                };
            } catch (Exception e) {
                return ToolResult.failure("edt_branch: " + e.getMessage()); //$NON-NLS-1$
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

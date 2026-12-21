// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.tools.forms;

import java.util.concurrent.CompletableFuture;

import com.codepilot1c.core.edt.metadata.EdtMetadataService;
import com.codepilot1c.core.tools.AbstractTool;
import com.codepilot1c.core.tools.ToolMeta;
import com.codepilot1c.core.tools.ToolParameters;
import com.codepilot1c.core.tools.ToolResult;
import com.google.gson.Gson;

/**
 * Read-only inspection of managed form ConditionalAppearance (ConditionalAppearance.dcssca) via EDT BM API.
 */
@ToolMeta(name = "inspect_form_conditional_appearance", category = "forms", tags = {"read-only", "workspace", "edt"})
public final class InspectFormConditionalAppearanceTool extends AbstractTool {

    private static final Gson GSON = new Gson();

    private static final String SCHEMA = """
            {
              "type": "object",
              "additionalProperties": false,
              "properties": {
                "project": {
                  "type": "string",
                  "description": "Имя EDT проекта"
                },
                "form_fqn": {
                  "type": "string",
                  "description": "FQN существующей формы, например DataProcessor.МояОбработка.Form.Форма"
                }
              },
              "required": ["project", "form_fqn"]
            }
            """;

    @Override
    public String getDescription() {
        return "Read managed form ConditionalAppearance rules (ConditionalAppearance.dcssca) natively through the EDT BM model: index, use, presentation, selection fields, filter items/groups, and appearance parameters (colors, fonts, visibility, text, etc.).";
    }

    @Override
    public String getParameterSchema() {
        return SCHEMA;
    }

    @Override
    protected CompletableFuture<ToolResult> doExecute(ToolParameters params) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String project = params.requireString("project");
                String formFqn = params.requireString("form_fqn");
                var result = new EdtMetadataService().inspectFormConditionalAppearance(project, formFqn);
                return ToolResult.success(GSON.toJson(result));
            } catch (Exception e) {
                return ToolResult.failure("inspect_form_conditional_appearance: " + e.getMessage());
            }
        });
    }
}

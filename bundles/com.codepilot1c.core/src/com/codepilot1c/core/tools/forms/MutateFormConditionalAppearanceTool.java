// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.tools.forms;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import com.codepilot1c.core.edt.metadata.EdtMetadataService;
import com.codepilot1c.core.tools.AbstractTool;
import com.codepilot1c.core.tools.ToolMeta;
import com.codepilot1c.core.tools.ToolParameters;
import com.codepilot1c.core.tools.ToolResult;
import com.google.gson.Gson;

/**
 * Mutating tool for managed form ConditionalAppearance (ConditionalAppearance.dcssca) via EDT BM API.
 */
@ToolMeta(name = "mutate_form_conditional_appearance", category = "forms", mutating = true, tags = {"workspace", "edt"})
public final class MutateFormConditionalAppearanceTool extends AbstractTool {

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
                },
                "operations": {
                  "type": "array",
                  "minItems": 1,
                  "items": {
                    "type": "object",
                    "properties": {
                      "op": {
                        "type": "string",
                        "enum": ["add", "update", "upsert", "remove", "move", "clear"],
                        "description": "Operation: add/update/upsert/remove/move/clear."
                      },
                      "index": {
                        "type": "integer",
                        "minimum": 0,
                        "description": "Zero-based rule index (target for update/remove, or insert position for add)."
                      },
                      "match_presentation": {
                        "type": "string",
                        "description": "Select existing rule by exact case-insensitive presentation text."
                      },
                      "to_index": {
                        "type": "integer",
                        "minimum": 0,
                        "description": "Destination index for move."
                      },
                      "use": {
                        "type": "boolean"
                      },
                      "presentation": {
                        "description": "Rule presentation string (ru) or locale map."
                      },
                      "selection": {
                        "type": "array",
                        "description": "Full replacement list of target form item names (strings or {field, use})."
                      },
                      "add_selection_fields": {
                        "type": "array",
                        "description": "Append form item names to selection without removing existing ones."
                      },
                      "remove_selection_fields": {
                        "type": "array",
                        "description": "Remove form item names from selection."
                      },
                      "filter": {
                        "type": "array",
                        "description": "Full replacement list of filter items ({kind:'comparison', left, comparisonType, right} or {kind:'group', groupType:'AndGroup'|'OrGroup'|'NotGroup', items:[...]}). Plain string in left is treated as DataCompositionField."
                      },
                      "add_filter_items": {
                        "type": "array",
                        "description": "Append filter items to existing filter."
                      },
                      "remove_filter_index": {
                        "type": "integer",
                        "minimum": 0
                      },
                      "appearance": {
                        "type": "array",
                        "description": "Full replacement list of appearance parameters [{parameter, use, value}]. Colors accept 'web:Orange', 'win:...', 'style:...', '#RRGGBB', 'rgb(r,g,b)', 'auto'; fonts accept {ref:'sys:DefaultGUIFont', bold:true, italic:true, height:10}; fields accept {type:'field', value:'...'}; texts accept string or {type:'local_string', value:{ru:'...'}}."
                      },
                      "set_appearance": {
                        "description": "Upsert one parameter object or array of parameter objects by parameter name without touching other appearance parameters."
                      },
                      "remove_appearance": {
                        "type": "array",
                        "description": "Remove appearance parameters by name."
                      },
                      "confirm": {
                        "type": "boolean",
                        "description": "Required true for clear."
                      }
                    },
                    "required": ["op"],
                    "additionalProperties": true
                  }
                }
              },
              "required": ["project", "form_fqn", "operations"]
            }
            """;

    @Override
    public String getDescription() {
        return "Add, update, upsert, remove, or reorder managed form ConditionalAppearance rules (ConditionalAppearance.dcssca) natively inside EDT BM transaction. Call inspect_form_conditional_appearance first to inspect rule indices and current fields/filters/appearance.";
    }

    @Override
    public String getParameterSchema() {
        return SCHEMA;
    }

    @SuppressWarnings("unchecked")
    @Override
    protected CompletableFuture<ToolResult> doExecute(ToolParameters params) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String project = params.requireString("project");
                String formFqn = params.requireString("form_fqn");
                Object rawOps = params.getRaw().get("operations");
                if (!(rawOps instanceof List<?> list) || list.isEmpty()) {
                    return ToolResult.failure("mutate_form_conditional_appearance: operations must be a non-empty array");
                }
                List<Map<String, Object>> ops = new ArrayList<>();
                for (Object item : list) {
                    if (item instanceof Map<?, ?> m) {
                        ops.add((Map<String, Object>) m);
                    }
                }
                var result = new EdtMetadataService().mutateFormConditionalAppearance(project, formFqn, ops);
                return ToolResult.success(GSON.toJson(result));
            } catch (Exception e) {
                return ToolResult.failure("mutate_form_conditional_appearance: " + e.getMessage());
            }
        });
    }
}

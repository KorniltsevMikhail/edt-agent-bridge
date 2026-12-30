// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.metadata;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import com._1c.g5.v8.dt.dcs.model.core.DataCompositionParameterUse;
import com._1c.g5.v8.dt.dcs.model.core.LocalString;
import com._1c.g5.v8.dt.dcs.model.core.Presentation;
import com._1c.g5.v8.dt.dcs.model.schema.DataCompositionSchemaDataSetField;
import com._1c.g5.v8.dt.dcs.model.schema.DataCompositionSchemaParameter;
import com._1c.g5.v8.dt.dcs.model.schema.DataSetField;
import com._1c.g5.v8.dt.form.model.DynamicListExtInfo;
import com._1c.g5.v8.dt.metadata.dbview.DbViewDef;

/**
 * Native EDT EMF inspector and mutator for {@link DynamicListExtInfo}.
 */
final class FormDynamicListHelper {

    private FormDynamicListHelper() {
    }

    static Map<String, Object> inspect(DynamicListExtInfo extInfo) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("customQuery", Boolean.valueOf(extInfo.isCustomQuery()));
        out.put("dynamicDataRead", Boolean.valueOf(extInfo.isDynamicDataRead()));
        out.put("autoFillAvailableFields", Boolean.valueOf(extInfo.isAutoFillAvailableFields()));
        out.put("autoSaveUserSettings", Boolean.valueOf(extInfo.isAutoSaveUserSettings()));
        out.put("getInvisibleFieldPresentations", Boolean.valueOf(extInfo.isGetInvisibleFieldPresentations()));
        if (extInfo.getMainTable() != null) {
            out.put("mainTable", formatMainTable(extInfo.getMainTable()));
        }
        if (extInfo.getKeyType() != null) {
            out.put("keyType", extInfo.getKeyType().getName());
        }
        if (!extInfo.getKeyField().isEmpty()) {
            out.put("keyField", new ArrayList<>(extInfo.getKeyField()));
        }
        if (extInfo.getQueryText() != null) {
            out.put("queryText", extInfo.getQueryText());
        }

        List<Map<String, Object>> fields = new ArrayList<>();
        for (DataSetField rawField : extInfo.getFields()) {
            if (rawField instanceof DataCompositionSchemaDataSetField field) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("dataPath", field.getDataPath());
                item.put("field", field.getField());
                Map<String, String> title = readPresentation(field.getTitle());
                if (!title.isEmpty()) {
                    item.put("title", title);
                }
                if (field.getPresentationExpression() != null && !field.getPresentationExpression().isBlank()) {
                    item.put("presentationExpression", field.getPresentationExpression());
                }
                if (field.getInHierarchyDataSet() != null && !field.getInHierarchyDataSet().isBlank()) {
                    item.put("inHierarchyDataSet", field.getInHierarchyDataSet());
                }
                if (field.getInHierarchyDataSetParameter() != null && !field.getInHierarchyDataSetParameter().isBlank()) {
                    item.put("inHierarchyDataSetParameter", field.getInHierarchyDataSetParameter());
                }
                fields.add(item);
            }
        }
        out.put("fields", fields);

        List<Map<String, Object>> parameters = new ArrayList<>();
        for (DataCompositionSchemaParameter param : extInfo.getParameters()) {
            if (param == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", param.getName());
            Map<String, String> title = readPresentation(param.getTitle());
            if (!title.isEmpty()) {
                item.put("title", title);
            }
            item.put("useRestriction", Boolean.valueOf(param.isUseRestriction()));
            if (param.getExpression() != null && !param.getExpression().isBlank()) {
                item.put("expression", param.getExpression());
            }
            item.put("valueListAllowed", Boolean.valueOf(param.isValueListAllowed()));
            item.put("availableAsField", Boolean.valueOf(param.isAvailableAsField()));
            item.put("denyIncompleteValues", Boolean.valueOf(param.isDenyIncompleteValues()));
            if (param.getUse() != null) {
                item.put("use", param.getUse().getName());
            }
            parameters.add(item);
        }
        out.put("parameters", parameters);
        return out;
    }

    static boolean isDynamicListDirectKey(String key) {
        if (key == null) {
            return false;
        }
        String norm = normalize(key);
        return norm.equals("maintable")
                || norm.equals("querytext")
                || norm.equals("customquery")
                || norm.equals("dynamicdataread")
                || norm.equals("autofillavailablefields")
                || norm.equals("autosaveusersettings")
                || norm.equals("getinvisiblefieldpresentations")
                || norm.equals("keyfield")
                || norm.equals("keyfields")
                || norm.equals("keytype")
                || norm.equals("fields")
                || norm.equals("parameters");
    }

    static void applyPatch(
            DynamicListExtInfo extInfo,
            Map<String, Object> rawPatch,
            Consumer<Map<String, Object>> scalarApplier) {
        applyPatch(extInfo, rawPatch, null, scalarApplier);
    }

    static void applyPatch(
            DynamicListExtInfo extInfo,
            Map<String, Object> rawPatch,
            Function<String, DbViewDef> mainTableResolver,
            Consumer<Map<String, Object>> scalarApplier) {
        Map<String, Object> remaining = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : rawPatch.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isBlank()) {
                continue;
            }
            Object val = entry.getValue();
            String norm = normalize(key);
            switch (norm) {
                case "maintable" -> applyMainTable(extInfo, val, mainTableResolver);
                case "querytext" -> extInfo.setQueryText(val == null ? "" : String.valueOf(val));
                case "customquery" -> extInfo.setCustomQuery(requireBoolean(val, key));
                case "dynamicdataread" -> extInfo.setDynamicDataRead(requireBoolean(val, key));
                case "autofillavailablefields" -> extInfo.setAutoFillAvailableFields(requireBoolean(val, key));
                case "autosaveusersettings" -> extInfo.setAutoSaveUserSettings(requireBoolean(val, key));
                case "getinvisiblefieldpresentations" -> extInfo.setGetInvisibleFieldPresentations(requireBoolean(val, key));
                case "keyfield", "keyfields" -> applyKeyFields(extInfo, val);
                case "fields" -> applyFieldsPatch(extInfo, val);
                case "parameters" -> applyParametersPatch(extInfo, val);
                default -> remaining.put(key, val);
            }
        }
        if (!remaining.isEmpty()) {
            scalarApplier.accept(remaining);
        }
    }

    private static String formatMainTable(DbViewDef mainTable) {
        if (mainTable.getName() != null && !mainTable.getName().isBlank()) {
            return mainTable.getName();
        }
        if (mainTable.getNameRu() != null && !mainTable.getNameRu().isBlank()) {
            return mainTable.getNameRu();
        }
        return String.valueOf(mainTable);
    }

    private static void applyMainTable(
            DynamicListExtInfo extInfo,
            Object value,
            Function<String, DbViewDef> mainTableResolver) {
        if (value == null) {
            extInfo.setMainTable(null);
            return;
        }
        if (value instanceof DbViewDef dbViewDef) {
            extInfo.setMainTable(dbViewDef);
            return;
        }
        if (!(value instanceof String rawText)) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "DynamicListExtInfo mainTable expects a table FQN string or null", false);
        }
        String tableFqn = rawText.trim();
        if (tableFqn.isEmpty()) {
            extInfo.setMainTable(null);
            return;
        }
        if (mainTableResolver == null) {
            throw new MetadataOperationException(
                    MetadataOperationCode.EDT_SERVICE_UNAVAILABLE,
                    "Cannot resolve DynamicList mainTable without configuration context: " + tableFqn, false);
        }
        DbViewDef resolved = mainTableResolver.apply(tableFqn);
        if (resolved == null) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Cannot resolve DynamicList mainTable: " + tableFqn
                            + " (use a valid metadata table FQN such as Catalog.<Name>, Document.<Name>, InformationRegister.<Name>, etc.)",
                    false);
        }
        extInfo.setMainTable(resolved);
    }

    private static void applyKeyFields(DynamicListExtInfo extInfo, Object value) {
        extInfo.getKeyField().clear();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    extInfo.getKeyField().add(String.valueOf(item).trim());
                }
            }
        } else if (value instanceof String s && !s.isBlank()) {
            extInfo.getKeyField().add(s.trim());
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyFieldsPatch(DynamicListExtInfo extInfo, Object raw) {
        boolean replaceAll = false;
        List<?> items;
        if (raw instanceof List<?> list) {
            items = list;
        } else if (raw instanceof Map<?, ?> map) {
            Object replace = getIgnoreCase((Map<String, Object>) map, "replace", "replace_all", "replaceAll");
            replaceAll = Boolean.TRUE.equals(parseBoolean(replace));
            Object listObj = getIgnoreCase((Map<String, Object>) map, "items", "fields");
            if (!(listObj instanceof List<?> list)) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "DynamicListExtInfo fields object requires an items array", false);
            }
            items = list;
        } else {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "DynamicListExtInfo fields must be an array or {replace, items}", false);
        }

        if (replaceAll) {
            extInfo.getFields().clear();
        }
        for (Object obj : items) {
            if (!(obj instanceof Map<?, ?> rawItem)) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Each DynamicListExtInfo field entry must be an object", false);
            }
            Map<String, Object> spec = (Map<String, Object>) rawItem;
            String action = stringOrDefault(getIgnoreCase(spec, "action", "op"), "upsert").toLowerCase(Locale.ROOT);
            String dataPath = trimOrNull(getIgnoreCase(spec, "dataPath", "data_path", "path"));
            String fieldName = trimOrNull(getIgnoreCase(spec, "field", "name"));
            if (dataPath == null) {
                dataPath = fieldName;
            }
            if (fieldName == null) {
                fieldName = dataPath;
            }
            if (dataPath == null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "DynamicListExtInfo field entry requires dataPath or field", false);
            }

            DataCompositionSchemaDataSetField existing = findField(extInfo, dataPath, fieldName);
            if ("remove".equals(action) || "delete".equals(action) || "drop".equals(action)) {
                if (existing != null) {
                    extInfo.getFields().remove(existing);
                }
                continue;
            }
            if ("update".equals(action) && existing == null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.METADATA_NOT_FOUND,
                        "DynamicListExtInfo field not found: " + dataPath, false);
            }
            if ("create".equals(action) && existing != null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.METADATA_ALREADY_EXISTS,
                        "DynamicListExtInfo field already exists: " + dataPath, false);
            }

            DataCompositionSchemaDataSetField target = existing;
            if (target == null) {
                target = com._1c.g5.v8.dt.dcs.model.schema.DcsFactory.eINSTANCE.createDataCompositionSchemaDataSetField();
                target.setDataPath(dataPath);
                target.setField(fieldName);
                extInfo.getFields().add(target);
            } else {
                if (hasKeyIgnoreCase(spec, "dataPath", "data_path", "path")) {
                    target.setDataPath(dataPath);
                }
                if (hasKeyIgnoreCase(spec, "field", "name")) {
                    target.setField(fieldName);
                }
            }

            if (hasKeyIgnoreCase(spec, "title")) {
                Object titleVal = getIgnoreCase(spec, "title");
                target.setTitle(toPresentation(titleVal));
            }
            if (hasKeyIgnoreCase(spec, "presentationExpression", "presentation_expression")) {
                Object expr = getIgnoreCase(spec, "presentationExpression", "presentation_expression");
                target.setPresentationExpression(expr == null ? null : String.valueOf(expr));
            }
            if (hasKeyIgnoreCase(spec, "inHierarchyDataSet", "in_hierarchy_data_set")) {
                Object val = getIgnoreCase(spec, "inHierarchyDataSet", "in_hierarchy_data_set");
                target.setInHierarchyDataSet(val == null ? null : String.valueOf(val));
            }
            if (hasKeyIgnoreCase(spec, "inHierarchyDataSetParameter", "in_hierarchy_data_set_parameter")) {
                Object val = getIgnoreCase(spec, "inHierarchyDataSetParameter", "in_hierarchy_data_set_parameter");
                target.setInHierarchyDataSetParameter(val == null ? null : String.valueOf(val));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyParametersPatch(DynamicListExtInfo extInfo, Object raw) {
        boolean replaceAll = false;
        List<?> items;
        if (raw instanceof List<?> list) {
            items = list;
        } else if (raw instanceof Map<?, ?> map) {
            Object replace = getIgnoreCase((Map<String, Object>) map, "replace", "replace_all", "replaceAll");
            replaceAll = Boolean.TRUE.equals(parseBoolean(replace));
            Object listObj = getIgnoreCase((Map<String, Object>) map, "items", "parameters");
            if (!(listObj instanceof List<?> list)) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "DynamicListExtInfo parameters object requires an items array", false);
            }
            items = list;
        } else {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "DynamicListExtInfo parameters must be an array or {replace, items}", false);
        }

        if (replaceAll) {
            extInfo.getParameters().clear();
        }
        for (Object obj : items) {
            if (!(obj instanceof Map<?, ?> rawItem)) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Each DynamicListExtInfo parameter entry must be an object", false);
            }
            Map<String, Object> spec = (Map<String, Object>) rawItem;
            String action = stringOrDefault(getIgnoreCase(spec, "action", "op"), "upsert").toLowerCase(Locale.ROOT);
            String name = trimOrNull(getIgnoreCase(spec, "name"));
            if (name == null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "DynamicListExtInfo parameter entry requires name", false);
            }

            DataCompositionSchemaParameter existing = findParameter(extInfo, name);
            if ("remove".equals(action) || "delete".equals(action) || "drop".equals(action)) {
                if (existing != null) {
                    extInfo.getParameters().remove(existing);
                }
                continue;
            }
            if ("update".equals(action) && existing == null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.METADATA_NOT_FOUND,
                        "DynamicListExtInfo parameter not found: " + name, false);
            }
            if ("create".equals(action) && existing != null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.METADATA_ALREADY_EXISTS,
                        "DynamicListExtInfo parameter already exists: " + name, false);
            }

            DataCompositionSchemaParameter target = existing;
            if (target == null) {
                target = com._1c.g5.v8.dt.dcs.model.schema.DcsFactory.eINSTANCE.createDataCompositionSchemaParameter();
                target.setName(name);
                extInfo.getParameters().add(target);
            }

            if (hasKeyIgnoreCase(spec, "title")) {
                target.setTitle(toPresentation(getIgnoreCase(spec, "title")));
            }
            if (hasKeyIgnoreCase(spec, "useRestriction", "use_restriction")) {
                target.setUseRestriction(requireBoolean(getIgnoreCase(spec, "useRestriction", "use_restriction"), "useRestriction"));
            }
            if (hasKeyIgnoreCase(spec, "expression")) {
                Object expr = getIgnoreCase(spec, "expression");
                target.setExpression(expr == null ? null : String.valueOf(expr));
            }
            if (hasKeyIgnoreCase(spec, "valueListAllowed", "value_list_allowed")) {
                target.setValueListAllowed(requireBoolean(getIgnoreCase(spec, "valueListAllowed", "value_list_allowed"), "valueListAllowed"));
            }
            if (hasKeyIgnoreCase(spec, "availableAsField", "available_as_field")) {
                target.setAvailableAsField(requireBoolean(getIgnoreCase(spec, "availableAsField", "available_as_field"), "availableAsField"));
            }
            if (hasKeyIgnoreCase(spec, "denyIncompleteValues", "deny_incomplete_values")) {
                target.setDenyIncompleteValues(requireBoolean(getIgnoreCase(spec, "denyIncompleteValues", "deny_incomplete_values"), "denyIncompleteValues"));
            }
            if (hasKeyIgnoreCase(spec, "use")) {
                String useText = trimOrNull(getIgnoreCase(spec, "use"));
                if (useText != null) {
                    DataCompositionParameterUse parsed = DataCompositionParameterUse.getByName(useText.toUpperCase(Locale.ROOT));
                    if (parsed == null) {
                        parsed = DataCompositionParameterUse.get(useText);
                    }
                    if (parsed == null) {
                        throw new MetadataOperationException(
                                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                                "Unsupported parameter use value: " + useText, false);
                    }
                    target.setUse(parsed);
                }
            }
        }
    }

    private static DataCompositionSchemaDataSetField findField(DynamicListExtInfo extInfo, String dataPath, String fieldName) {
        for (DataSetField raw : extInfo.getFields()) {
            if (raw instanceof DataCompositionSchemaDataSetField f) {
                if (dataPath != null && dataPath.equalsIgnoreCase(f.getDataPath())) {
                    return f;
                }
                if (fieldName != null && fieldName.equalsIgnoreCase(f.getField())) {
                    return f;
                }
            }
        }
        return null;
    }

    private static DataCompositionSchemaParameter findParameter(DynamicListExtInfo extInfo, String name) {
        for (DataCompositionSchemaParameter p : extInfo.getParameters()) {
            if (p != null && name.equalsIgnoreCase(p.getName())) {
                return p;
            }
        }
        return null;
    }

    static Map<String, String> readPresentation(Presentation presentation) {
        Map<String, String> out = new LinkedHashMap<>();
        if (presentation == null) {
            return out;
        }
        if (presentation.getLocalValue() != null && !presentation.getLocalValue().getContent().isEmpty()) {
            for (Map.Entry<String, String> e : presentation.getLocalValue().getContent().entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    out.put(e.getKey(), e.getValue());
                }
            }
        } else if (presentation.getValue() != null && !presentation.getValue().isEmpty()) {
            out.put("ru", presentation.getValue());
        }
        return out;
    }

    static Presentation toPresentation(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            if (s.isEmpty()) {
                return null;
            }
            Presentation presentation = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createPresentation();
            LocalString ls = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createLocalString();
            ls.getContent().put("ru", s);
            presentation.setLocalValue(ls);
            return presentation;
        }
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                return null;
            }
            Presentation presentation = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createPresentation();
            LocalString ls = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createLocalString();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    String lang = String.valueOf(e.getKey()).trim();
                    if (!lang.isEmpty()) {
                        ls.getContent().put(lang, String.valueOf(e.getValue()));
                    }
                }
            }
            if (ls.getContent().isEmpty()) {
                return null;
            }
            presentation.setLocalValue(ls);
            return presentation;
        }
        throw new MetadataOperationException(
                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                "Presentation/title expects string or locale map", false);
    }

    private static String normalize(String s) {
        return s.replace("_", "").replace("-", "").trim().toLowerCase(Locale.ROOT);
    }

    private static boolean hasKeyIgnoreCase(Map<String, Object> map, String... names) {
        for (String k : map.keySet()) {
            if (k == null) continue;
            for (String n : names) {
                if (k.equalsIgnoreCase(n)) return true;
            }
        }
        return false;
    }

    private static Object getIgnoreCase(Map<String, Object> map, String... names) {
        for (String n : names) {
            for (Map.Entry<String, Object> e : map.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase(n)) {
                    return e.getValue();
                }
            }
        }
        return null;
    }

    private static String trimOrNull(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? null : s;
    }

    private static String stringOrDefault(Object value, String def) {
        String s = trimOrNull(value);
        return s == null ? def : s;
    }

    private static Boolean parseBoolean(Object value) {
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) {
            if ("true".equalsIgnoreCase(s.trim())) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s.trim())) return Boolean.FALSE;
        }
        return null;
    }

    private static boolean requireBoolean(Object value, String fieldName) {
        Boolean parsed = parseBoolean(value);
        if (parsed == null) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    fieldName + " expects boolean value", false);
        }
        return parsed.booleanValue();
    }
}

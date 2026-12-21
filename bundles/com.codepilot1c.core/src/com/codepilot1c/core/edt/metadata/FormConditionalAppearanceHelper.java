// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.metadata;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceReference;

import com._1c.g5.v8.dt.dcs.model.core.DataCompositionAppearance;
import com._1c.g5.v8.dt.dcs.model.core.DataCompositionField;
import com._1c.g5.v8.dt.dcs.model.core.DataCompositionParameter;
import com._1c.g5.v8.dt.dcs.model.core.DataCompositionParameterValue;
import com._1c.g5.v8.dt.dcs.model.core.LocalString;
import com._1c.g5.v8.dt.dcs.model.core.Presentation;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionAppearanceField;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionAppearanceFields;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionComparisonType;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionConditionalAppearance;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionConditionalAppearanceItem;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionFilter;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionFilterItem;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionFilterItemGroup;
import com._1c.g5.v8.dt.dcs.model.settings.DataCompositionFilterItemsGroupType;
import com._1c.g5.v8.dt.dcs.model.settings.FilterItem;
import com._1c.g5.v8.dt.dcs.model.settings.SettingsParameterValue;
import com._1c.g5.v8.dt.form.model.Form;
import com._1c.g5.v8.dt.mcore.AutoColor;
import com._1c.g5.v8.dt.mcore.AutoFont;
import com._1c.g5.v8.dt.mcore.BooleanValue;
import com._1c.g5.v8.dt.mcore.Color;
import com._1c.g5.v8.dt.mcore.ColorDef;
import com._1c.g5.v8.dt.mcore.ColorRef;
import com._1c.g5.v8.dt.mcore.ColorValue;
import com._1c.g5.v8.dt.mcore.Font;
import com._1c.g5.v8.dt.mcore.FontDef;
import com._1c.g5.v8.dt.mcore.FontRef;
import com._1c.g5.v8.dt.mcore.FontValue;
import com._1c.g5.v8.dt.mcore.McoreFactory;
import com._1c.g5.v8.dt.mcore.NamedElement;
import com._1c.g5.v8.dt.mcore.NullValue;
import com._1c.g5.v8.dt.mcore.NumberValue;
import com._1c.g5.v8.dt.mcore.StringValue;
import com._1c.g5.v8.dt.mcore.UndefinedValue;
import com._1c.g5.v8.dt.mcore.Value;
import com._1c.g5.v8.dt.platform.registries.IColorRegistry;
import com._1c.g5.v8.dt.platform.registries.IFontRegistry;
import com._1c.g5.v8.dt.platform.version.Version;

/**
 * Native EDT EMF inspector and mutator for {@link Form#getConditionalAppearance()}
 * (serialized by EDT to {@code ConditionalAppearance.dcssca}).
 */
final class FormConditionalAppearanceHelper {

    private static final Pattern RGB_PATTERN = Pattern.compile("^rgb\\(\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*\\)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEX_PATTERN = Pattern.compile("^#?([0-9a-fA-F]{6})$");

    private static final Set<String> COLOR_PARAMS = Set.of(
            "цветтекста", "цветфона", "цветрамки", "textcolor", "backcolor", "bordercolor");
    private static final Set<String> FONT_PARAMS = Set.of("шрифт", "font");
    private static final Set<String> LOCAL_STRING_PARAMS = Set.of(
            "текст", "text", "формат", "format", "заголовок", "title");

    private FormConditionalAppearanceHelper() {
    }

    static Map<String, Object> inspect(Form formModel, Version version) {
        Map<String, Object> out = new LinkedHashMap<>();
        DataCompositionConditionalAppearance ca = formModel.getConditionalAppearance();
        List<Map<String, Object>> items = new ArrayList<>();
        if (ca != null) {
            IColorRegistry colorRegistry = tryResolveService(IColorRegistry.class);
            IFontRegistry fontRegistry = tryResolveService(IFontRegistry.class);
            int idx = 0;
            for (DataCompositionConditionalAppearanceItem item : ca.getItems()) {
                if (item == null) {
                    idx++;
                    continue;
                }
                items.add(serializeItem(item, idx, version, colorRegistry, fontRegistry));
                idx++;
            }
        }
        out.put("count", Integer.valueOf(items.size()));
        out.put("items", items);
        return out;
    }

    static List<String> applyOperations(
            Form formModel,
            Version version,
            List<Map<String, Object>> operations) {
        if (operations == null || operations.isEmpty()) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_METADATA_CHANGE,
                    "ConditionalAppearance operations list must not be empty", false);
        }
        DataCompositionConditionalAppearance ca = formModel.getConditionalAppearance();
        if (ca == null) {
            ca = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE.createDataCompositionConditionalAppearance();
            formModel.setConditionalAppearance(ca);
        }
        IColorRegistry colorRegistry = tryResolveService(IColorRegistry.class);
        IFontRegistry fontRegistry = tryResolveService(IFontRegistry.class);
        List<String> summaries = new ArrayList<>();

        for (Map<String, Object> opSpec : operations) {
            if (opSpec == null || opSpec.isEmpty()) {
                continue;
            }
            String action = stringOrDefault(getIgnoreCase(opSpec, "op", "action"), "").toLowerCase(Locale.ROOT);
            switch (action) {
                case "add", "create" -> {
                    DataCompositionConditionalAppearanceItem item = createEmptyItem();
                    applyItemPatch(item, opSpec, version, colorRegistry, fontRegistry);
                    Integer index = asOptionalInt(getIgnoreCase(opSpec, "index"));
                    if (index != null && index.intValue() >= 0 && index.intValue() <= ca.getItems().size()) {
                        ca.getItems().add(index.intValue(), item);
                    } else {
                        ca.getItems().add(item);
                    }
                    summaries.add("added rule '" + presentationSummary(item) + "' at index " + ca.getItems().indexOf(item));
                }
                case "update", "patch" -> {
                    DataCompositionConditionalAppearanceItem target = resolveTargetItem(ca, opSpec, true);
                    applyItemPatch(target, opSpec, version, colorRegistry, fontRegistry);
                    summaries.add("updated rule '" + presentationSummary(target) + "' at index " + ca.getItems().indexOf(target));
                }
                case "upsert" -> {
                    DataCompositionConditionalAppearanceItem target = resolveTargetItem(ca, opSpec, false);
                    if (target == null) {
                        target = createEmptyItem();
                        applyItemPatch(target, opSpec, version, colorRegistry, fontRegistry);
                        Integer index = asOptionalInt(getIgnoreCase(opSpec, "index"));
                        if (index != null && index.intValue() >= 0 && index.intValue() <= ca.getItems().size()) {
                            ca.getItems().add(index.intValue(), target);
                        } else {
                            ca.getItems().add(target);
                        }
                        summaries.add("created rule '" + presentationSummary(target) + "' at index " + ca.getItems().indexOf(target));
                    } else {
                        applyItemPatch(target, opSpec, version, colorRegistry, fontRegistry);
                        summaries.add("updated rule '" + presentationSummary(target) + "' at index " + ca.getItems().indexOf(target));
                    }
                }
                case "remove", "delete" -> {
                    DataCompositionConditionalAppearanceItem target = resolveTargetItem(ca, opSpec, true);
                    int oldIdx = ca.getItems().indexOf(target);
                    String label = presentationSummary(target);
                    ca.getItems().remove(target);
                    summaries.add("removed rule '" + label + "' from index " + oldIdx);
                }
                case "move", "reorder" -> {
                    DataCompositionConditionalAppearanceItem target = resolveTargetItem(ca, opSpec, true);
                    Integer toIndex = asOptionalInt(getIgnoreCase(opSpec, "to_index", "toIndex", "target_index"));
                    if (toIndex == null || toIndex.intValue() < 0 || toIndex.intValue() >= ca.getItems().size()) {
                        throw new MetadataOperationException(
                                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                                "move requires valid to_index in [0, " + (ca.getItems().size() - 1) + "]", false);
                    }
                    int fromIdx = ca.getItems().indexOf(target);
                    ca.getItems().move(toIndex.intValue(), fromIdx);
                    summaries.add("moved rule '" + presentationSummary(target) + "' from " + fromIdx + " to " + toIndex);
                }
                case "clear" -> {
                    if (!Boolean.TRUE.equals(parseBoolean(getIgnoreCase(opSpec, "confirm")))) {
                        throw new MetadataOperationException(
                                MetadataOperationCode.INVALID_METADATA_CHANGE,
                                "clear requires confirm=true", false);
                    }
                    int removed = ca.getItems().size();
                    ca.getItems().clear();
                    summaries.add("cleared " + removed + " rules");
                }
                default -> throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_METADATA_CHANGE,
                        "Unsupported ConditionalAppearance operation: " + action
                                + " (expected add, update, upsert, remove, move, clear)", false);
            }
        }
        return summaries;
    }

    private static DataCompositionConditionalAppearanceItem createEmptyItem() {
        var sf = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE;
        var cf = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE;
        DataCompositionConditionalAppearanceItem item = sf.createDataCompositionConditionalAppearanceItem();
        item.setUse(true);
        item.setSelection(sf.createDataCompositionAppearanceFields());
        item.setFilter(sf.createDataCompositionFilter());
        item.setAppearance(cf.createDataCompositionAppearance());
        return item;
    }

    private static DataCompositionConditionalAppearanceItem resolveTargetItem(
            DataCompositionConditionalAppearance ca,
            Map<String, Object> spec,
            boolean required) {
        Integer idx = asOptionalInt(getIgnoreCase(spec, "index", "from_index", "fromIndex"));
        if (idx != null) {
            if (idx.intValue() < 0 || idx.intValue() >= ca.getItems().size()) {
                if (required) {
                    throw new MetadataOperationException(
                            MetadataOperationCode.METADATA_NOT_FOUND,
                            "ConditionalAppearance item index out of range: " + idx + " (count=" + ca.getItems().size() + ")",
                            false);
                }
                return null;
            }
            return ca.getItems().get(idx.intValue());
        }
        String match = trimOrNull(getIgnoreCase(spec, "match_presentation", "matchPresentation"));
        if (match == null && !required) {
            Object p = getIgnoreCase(spec, "presentation");
            if (p instanceof String s && !s.isBlank()) {
                match = s.trim();
            } else if (p instanceof Map<?, ?> m && m.get("ru") != null) {
                match = String.valueOf(m.get("ru")).trim();
            }
        }
        if (match != null) {
            for (DataCompositionConditionalAppearanceItem item : ca.getItems()) {
                Map<String, String> pres = FormDynamicListHelper.readPresentation(item.getPresentation());
                for (String text : pres.values()) {
                    if (text != null && text.trim().equalsIgnoreCase(match)) {
                        return item;
                    }
                }
            }
            if (required) {
                throw new MetadataOperationException(
                        MetadataOperationCode.METADATA_NOT_FOUND,
                        "ConditionalAppearance item not found by presentation: " + match, false);
            }
            return null;
        }
        if (required) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_METADATA_CHANGE,
                    "Specify index or match_presentation to select a ConditionalAppearance item", false);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void applyItemPatch(
            DataCompositionConditionalAppearanceItem item,
            Map<String, Object> spec,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        if (hasKeyIgnoreCase(spec, "use")) {
            Boolean u = parseBoolean(getIgnoreCase(spec, "use"));
            if (u == null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "use must be boolean", false);
            }
            item.setUse(u.booleanValue());
        }
        if (hasKeyIgnoreCase(spec, "presentation")) {
            item.setPresentation(FormDynamicListHelper.toPresentation(getIgnoreCase(spec, "presentation")));
        }

        // Selection (fields affected by the rule)
        if (hasKeyIgnoreCase(spec, "selection")) {
            DataCompositionAppearanceFields fields = item.getSelection();
            if (fields == null) {
                fields = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE.createDataCompositionAppearanceFields();
                item.setSelection(fields);
            }
            fields.getItems().clear();
            Object rawSel = getIgnoreCase(spec, "selection");
            if (rawSel instanceof List<?> list) {
                for (Object entry : list) {
                    addSelectionField(fields, entry);
                }
            }
        }
        if (hasKeyIgnoreCase(spec, "add_selection_fields", "addSelectionFields")) {
            DataCompositionAppearanceFields fields = item.getSelection();
            if (fields == null) {
                fields = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE.createDataCompositionAppearanceFields();
                item.setSelection(fields);
            }
            Object raw = getIgnoreCase(spec, "add_selection_fields", "addSelectionFields");
            if (raw instanceof List<?> list) {
                for (Object entry : list) {
                    addSelectionField(fields, entry);
                }
            }
        }
        if (hasKeyIgnoreCase(spec, "remove_selection_fields", "removeSelectionFields")) {
            DataCompositionAppearanceFields fields = item.getSelection();
            Object raw = getIgnoreCase(spec, "remove_selection_fields", "removeSelectionFields");
            if (fields != null && raw instanceof List<?> list) {
                for (Object entry : list) {
                    String name = trimOrNull(entry);
                    if (name == null) continue;
                    fields.getItems().removeIf(f -> f != null && f.getField() != null
                            && name.equalsIgnoreCase(f.getField().getValue()));
                }
            }
        }

        // Filter
        if (hasKeyIgnoreCase(spec, "filter")) {
            DataCompositionFilter filter = item.getFilter();
            if (filter == null) {
                filter = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE.createDataCompositionFilter();
                item.setFilter(filter);
            }
            filter.getItems().clear();
            Object rawFilter = getIgnoreCase(spec, "filter");
            if (rawFilter instanceof List<?> list) {
                for (Object entry : list) {
                    filter.getItems().add(buildFilterItem(entry, version, colorRegistry, fontRegistry));
                }
            }
        }
        if (hasKeyIgnoreCase(spec, "add_filter_items", "addFilterItems")) {
            DataCompositionFilter filter = item.getFilter();
            if (filter == null) {
                filter = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE.createDataCompositionFilter();
                item.setFilter(filter);
            }
            Object raw = getIgnoreCase(spec, "add_filter_items", "addFilterItems");
            if (raw instanceof List<?> list) {
                for (Object entry : list) {
                    filter.getItems().add(buildFilterItem(entry, version, colorRegistry, fontRegistry));
                }
            }
        }
        if (hasKeyIgnoreCase(spec, "remove_filter_index", "removeFilterIndex")) {
            DataCompositionFilter filter = item.getFilter();
            Integer fi = asOptionalInt(getIgnoreCase(spec, "remove_filter_index", "removeFilterIndex"));
            if (filter != null && fi != null && fi.intValue() >= 0 && fi.intValue() < filter.getItems().size()) {
                filter.getItems().remove(fi.intValue());
            }
        }

        // Appearance parameters
        if (hasKeyIgnoreCase(spec, "appearance")) {
            DataCompositionAppearance app = item.getAppearance();
            if (app == null) {
                app = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createDataCompositionAppearance();
                item.setAppearance(app);
            }
            app.getItems().clear();
            Object rawApp = getIgnoreCase(spec, "appearance");
            if (rawApp instanceof List<?> list) {
                for (Object entry : list) {
                    if (entry instanceof Map<?, ?> m) {
                        app.getItems().add(buildAppearanceParam((Map<String, Object>) m, version, colorRegistry, fontRegistry));
                    }
                }
            }
        }
        if (hasKeyIgnoreCase(spec, "set_appearance", "setAppearance")) {
            DataCompositionAppearance app = item.getAppearance();
            if (app == null) {
                app = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createDataCompositionAppearance();
                item.setAppearance(app);
            }
            Object raw = getIgnoreCase(spec, "set_appearance", "setAppearance");
            if (raw instanceof List<?> list) {
                for (Object entry : list) {
                    if (entry instanceof Map<?, ?> m) {
                        upsertAppearanceParam(app, (Map<String, Object>) m, version, colorRegistry, fontRegistry);
                    }
                }
            } else if (raw instanceof Map<?, ?> m) {
                upsertAppearanceParam(app, (Map<String, Object>) m, version, colorRegistry, fontRegistry);
            }
        }
        if (hasKeyIgnoreCase(spec, "remove_appearance", "removeAppearance")) {
            DataCompositionAppearance app = item.getAppearance();
            Object raw = getIgnoreCase(spec, "remove_appearance", "removeAppearance");
            if (app != null && raw instanceof List<?> list) {
                for (Object entry : list) {
                    String paramName = trimOrNull(entry);
                    if (paramName == null) continue;
                    app.getItems().removeIf(pv -> pv != null && pv.getParameter() != null
                            && paramName.equalsIgnoreCase(pv.getParameter().getValue()));
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void addSelectionField(DataCompositionAppearanceFields fields, Object entry) {
        String fieldName;
        boolean use = true;
        if (entry instanceof String s) {
            fieldName = s.trim();
        } else if (entry instanceof Map<?, ?> rawMap) {
            Map<String, Object> m = (Map<String, Object>) rawMap;
            fieldName = trimOrNull(getIgnoreCase(m, "field", "name"));
            Boolean u = parseBoolean(getIgnoreCase(m, "use"));
            if (u != null) use = u.booleanValue();
        } else {
            return;
        }
        if (fieldName == null || fieldName.isEmpty()) {
            return;
        }
        for (DataCompositionAppearanceField existing : fields.getItems()) {
            if (existing != null && existing.getField() != null
                    && fieldName.equalsIgnoreCase(existing.getField().getValue())) {
                existing.setUse(use);
                return;
            }
        }
        DataCompositionAppearanceField field = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE.createDataCompositionAppearanceField();
        field.setUse(use);
        DataCompositionField ref = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createDataCompositionField();
        ref.setValue(fieldName);
        field.setField(ref);
        fields.getItems().add(field);
    }

    @SuppressWarnings("unchecked")
    private static FilterItem buildFilterItem(
            Object raw,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        if (!(raw instanceof Map<?, ?> rawMap)) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Filter entry must be an object", false);
        }
        Map<String, Object> spec = (Map<String, Object>) rawMap;
        String kind = stringOrDefault(getIgnoreCase(spec, "kind", "type"), "").toLowerCase(Locale.ROOT);
        boolean isGroup = "group".equals(kind) || "filteritemgroup".equals(kind)
                || hasKeyIgnoreCase(spec, "groupType", "group_type", "items");
        var sf = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE;

        if (isGroup) {
            DataCompositionFilterItemGroup group = sf.createDataCompositionFilterItemGroup();
            Boolean use = parseBoolean(getIgnoreCase(spec, "use"));
            group.setUse(use == null || use.booleanValue());
            String gtText = stringOrDefault(getIgnoreCase(spec, "groupType", "group_type"), "AndGroup");
            group.setGroupType(resolveGroupType(gtText));
            if (hasKeyIgnoreCase(spec, "presentation")) {
                group.setPresentation(FormDynamicListHelper.toPresentation(getIgnoreCase(spec, "presentation")));
            }
            Object itemsObj = getIgnoreCase(spec, "items");
            if (itemsObj instanceof List<?> list) {
                for (Object child : list) {
                    group.getItems().add(buildFilterItem(child, version, colorRegistry, fontRegistry));
                }
            }
            return group;
        }

        DataCompositionFilterItem item = sf.createDataCompositionFilterItem();
        Boolean use = parseBoolean(getIgnoreCase(spec, "use"));
        item.setUse(use == null || use.booleanValue());

        Object leftRaw = getIgnoreCase(spec, "left");
        if (leftRaw == null) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Filter comparison requires 'left'", false);
        }
        item.setLeft(buildValue(leftRaw, true, null, version, colorRegistry, fontRegistry));

        String cmpText = stringOrDefault(getIgnoreCase(spec, "comparisonType", "comparison_type", "comparison"), "Equal");
        item.setComparisonType(resolveComparisonType(cmpText));

        if (hasKeyIgnoreCase(spec, "right")) {
            Object rightRaw = getIgnoreCase(spec, "right");
            if (rightRaw instanceof List<?> rightList) {
                for (Object rv : rightList) {
                    item.getRight().add(buildValue(rv, false, null, version, colorRegistry, fontRegistry));
                }
            } else if (rightRaw != null) {
                item.getRight().add(buildValue(rightRaw, false, null, version, colorRegistry, fontRegistry));
            }
        }
        if (hasKeyIgnoreCase(spec, "presentation")) {
            item.setPresentation(FormDynamicListHelper.toPresentation(getIgnoreCase(spec, "presentation")));
        }
        return item;
    }

    private static void upsertAppearanceParam(
            DataCompositionAppearance app,
            Map<String, Object> spec,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        String paramName = trimOrNull(getIgnoreCase(spec, "parameter", "name"));
        if (paramName == null) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Appearance parameter requires 'parameter' name", false);
        }
        SettingsParameterValue built = buildAppearanceParam(spec, version, colorRegistry, fontRegistry);
        for (int i = 0; i < app.getItems().size(); i++) {
            DataCompositionParameterValue existing = app.getItems().get(i);
            if (existing != null && existing.getParameter() != null
                    && paramName.equalsIgnoreCase(existing.getParameter().getValue())) {
                app.getItems().set(i, built);
                return;
            }
        }
        app.getItems().add(built);
    }

    private static SettingsParameterValue buildAppearanceParam(
            Map<String, Object> spec,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        String paramName = trimOrNull(getIgnoreCase(spec, "parameter", "name"));
        if (paramName == null) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Appearance entry requires 'parameter'", false);
        }
        SettingsParameterValue pv = com._1c.g5.v8.dt.dcs.model.settings.DcsFactory.eINSTANCE.createSettingsParameterValue();
        Boolean use = parseBoolean(getIgnoreCase(spec, "use"));
        pv.setUse(use == null || use.booleanValue());
        DataCompositionParameter param = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createDataCompositionParameter();
        param.setValue(paramName);
        pv.setParameter(param);

        Object rawValue = getIgnoreCase(spec, "value");
        if (rawValue != null) {
            pv.getValues().add(buildValue(rawValue, false, paramName, version, colorRegistry, fontRegistry));
        }
        return pv;
    }

    @SuppressWarnings("unchecked")
    private static Value buildValue(
            Object raw,
            boolean defaultStringAsField,
            String appearanceParamHint,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        if (raw == null) {
            return McoreFactory.eINSTANCE.createNullValue();
        }
        if (raw instanceof Boolean b) {
            BooleanValue bv = McoreFactory.eINSTANCE.createBooleanValue();
            bv.setValue(b.booleanValue());
            return bv;
        }
        if (raw instanceof Number n) {
            NumberValue nv = McoreFactory.eINSTANCE.createNumberValue();
            nv.setValue(new BigDecimal(n.toString()));
            return nv;
        }
        if (raw instanceof String s) {
            if (appearanceParamHint != null) {
                String hint = appearanceParamHint.replace("_", "").trim().toLowerCase(Locale.ROOT);
                if (COLOR_PARAMS.contains(hint)) {
                    return buildColorValue(s, version, colorRegistry);
                }
                if (FONT_PARAMS.contains(hint)) {
                    return buildFontValue(Map.of("ref", s), version, fontRegistry);
                }
                if (LOCAL_STRING_PARAMS.contains(hint)) {
                    LocalString ls = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createLocalString();
                    ls.getContent().put("ru", s);
                    return ls;
                }
            }
            if (defaultStringAsField) {
                DataCompositionField f = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createDataCompositionField();
                f.setValue(s);
                return f;
            }
            StringValue sv = McoreFactory.eINSTANCE.createStringValue();
            sv.setValue(s);
            return sv;
        }
        if (raw instanceof Map<?, ?> rawMap) {
            Map<String, Object> m = (Map<String, Object>) rawMap;
            String type = stringOrDefault(getIgnoreCase(m, "type"), "").toLowerCase(Locale.ROOT);
            if (type.isEmpty() && appearanceParamHint != null
                    && FONT_PARAMS.contains(appearanceParamHint.replace("_", "").trim().toLowerCase(Locale.ROOT))) {
                type = "font";
            }
            Object val = getIgnoreCase(m, "value");
            return switch (type) {
                case "field" -> {
                    DataCompositionField f = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createDataCompositionField();
                    f.setValue(String.valueOf(val));
                    yield f;
                }
                case "boolean", "bool" -> {
                    BooleanValue bv = McoreFactory.eINSTANCE.createBooleanValue();
                    Boolean parsed = parseBoolean(val);
                    if (parsed == null) throw new MetadataOperationException(MetadataOperationCode.INVALID_PROPERTY_VALUE, "boolean value required", false);
                    bv.setValue(parsed.booleanValue());
                    yield bv;
                }
                case "string", "str" -> {
                    StringValue sv = McoreFactory.eINSTANCE.createStringValue();
                    sv.setValue(val == null ? "" : String.valueOf(val));
                    yield sv;
                }
                case "number", "num" -> {
                    NumberValue nv = McoreFactory.eINSTANCE.createNumberValue();
                    nv.setValue(new BigDecimal(String.valueOf(val)));
                    yield nv;
                }
                case "null" -> McoreFactory.eINSTANCE.createNullValue();
                case "undefined" -> McoreFactory.eINSTANCE.createUndefinedValue();
                case "local_string", "localstring" -> {
                    LocalString ls = com._1c.g5.v8.dt.dcs.model.core.DcsFactory.eINSTANCE.createLocalString();
                    if (val instanceof Map<?, ?> locMap) {
                        for (Map.Entry<?, ?> e : locMap.entrySet()) {
                            if (e.getKey() != null && e.getValue() != null) {
                                ls.getContent().put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                            }
                        }
                    } else {
                        ls.getContent().put("ru", val == null ? "" : String.valueOf(val));
                    }
                    yield ls;
                }
                case "color" -> buildColorValue(val != null ? val : m, version, colorRegistry);
                case "font" -> buildFontValue(val instanceof Map<?, ?> fm ? (Map<String, Object>) fm : m, version, fontRegistry);
                default -> throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Unsupported ConditionalAppearance value type: '" + type
                                + "' (expected field, boolean, string, number, null, undefined, local_string, color, font)",
                        false);
            };
        }
        throw new MetadataOperationException(
                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                "Unsupported value object: " + raw.getClass().getSimpleName(), false);
    }

    @SuppressWarnings("unchecked")
    private static ColorValue buildColorValue(Object spec, Version version, IColorRegistry registry) {
        ColorValue cv = McoreFactory.eINSTANCE.createColorValue();
        if (spec instanceof Map<?, ?> rawMap) {
            Map<String, Object> m = (Map<String, Object>) rawMap;
            Integer r = asOptionalInt(getIgnoreCase(m, "r", "red"));
            Integer g = asOptionalInt(getIgnoreCase(m, "g", "green"));
            Integer b = asOptionalInt(getIgnoreCase(m, "b", "blue"));
            if (r != null && g != null && b != null) {
                ColorDef def = McoreFactory.eINSTANCE.createColorDef();
                def.setRed(r.intValue());
                def.setGreen(g.intValue());
                def.setBlue(b.intValue());
                cv.setValue(def);
                return cv;
            }
            Object ref = getIgnoreCase(m, "ref", "name", "value");
            if (ref != null) {
                return buildColorValue(String.valueOf(ref), version, registry);
            }
        }
        String text = String.valueOf(spec).trim();
        if ("auto".equalsIgnoreCase(text)) {
            cv.setValue(McoreFactory.eINSTANCE.createAutoColor());
            return cv;
        }
        Matcher rgb = RGB_PATTERN.matcher(text);
        if (rgb.matches()) {
            ColorDef def = McoreFactory.eINSTANCE.createColorDef();
            def.setRed(Integer.parseInt(rgb.group(1)));
            def.setGreen(Integer.parseInt(rgb.group(2)));
            def.setBlue(Integer.parseInt(rgb.group(3)));
            cv.setValue(def);
            return cv;
        }
        Matcher hex = HEX_PATTERN.matcher(text);
        if (hex.matches()) {
            String h = hex.group(1);
            ColorDef def = McoreFactory.eINSTANCE.createColorDef();
            def.setRed(Integer.parseInt(h.substring(0, 2), 16));
            def.setGreen(Integer.parseInt(h.substring(2, 4), 16));
            def.setBlue(Integer.parseInt(h.substring(4, 6), 16));
            cv.setValue(def);
            return cv;
        }
        Color resolved = resolveNamedColor(text, version, registry);
        if (resolved == null) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Unknown 1C color: " + text + " (use e.g. web:Orange, win:ButtonFace, style:NegativeTextColor, #RRGGBB, rgb(r,g,b), or auto)",
                    false);
        }
        ColorRef ref = McoreFactory.eINSTANCE.createColorRef();
        ref.setColor(resolved);
        cv.setValue(ref);
        return cv;
    }

    private static Color resolveNamedColor(String text, Version version, IColorRegistry registry) {
        if (registry == null) {
            return null;
        }
        Version v = version != null ? version : Version.LATEST;
        int colon = text.indexOf(':');
        if (colon > 0) {
            String prefix = text.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String name = text.substring(colon + 1).trim();
            return switch (prefix) {
                case "web" -> findCaseInsensitive(registry.getWebColors(v), name);
                case "win", "windows", "sys", "system" -> findCaseInsensitive(registry.getSystemColors(v), name);
                case "style" -> findCaseInsensitive(registry.getStyleColors(v), name);
                case "palette" -> findCaseInsensitive(registry.getPaletteColors(v), name);
                default -> registry.getColor(text, v);
            };
        }
        Color hit = findCaseInsensitive(registry.getWebColors(v), text);
        if (hit == null) hit = findCaseInsensitive(registry.getStyleColors(v), text);
        if (hit == null) hit = findCaseInsensitive(registry.getSystemColors(v), text);
        if (hit == null) hit = registry.getColor(text, v);
        return hit;
    }

    private static FontValue buildFontValue(Map<String, Object> spec, Version version, IFontRegistry registry) {
        FontValue fv = McoreFactory.eINSTANCE.createFontValue();
        String refText = trimOrNull(getIgnoreCase(spec, "ref", "name"));
        if ("auto".equalsIgnoreCase(refText)) {
            fv.setValue(McoreFactory.eINSTANCE.createAutoFont());
            return fv;
        }
        if (refText != null) {
            Font base = resolveNamedFont(refText, version, registry);
            if (base == null) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Unknown 1C font reference: " + refText + " (use e.g. sys:DefaultGUIFont or style:TextFont)",
                        false);
            }
            FontRef ref = McoreFactory.eINSTANCE.createFontRef();
            ref.setFont(base);
            applyFontAttributes(ref, spec);
            fv.setValue(ref);
            return fv;
        }
        FontDef def = McoreFactory.eINSTANCE.createFontDef();
        applyFontAttributes(def, spec);
        fv.setValue(def);
        return fv;
    }

    private static void applyFontAttributes(com._1c.g5.v8.dt.mcore.MutableFont font, Map<String, Object> spec) {
        String faceName = trimOrNull(getIgnoreCase(spec, "faceName", "face_name"));
        if (faceName != null) font.setFaceName(faceName);
        Object height = getIgnoreCase(spec, "height", "size");
        if (height instanceof Number n) font.setHeight(n.floatValue());
        Boolean bold = parseBoolean(getIgnoreCase(spec, "bold"));
        if (bold != null) font.setBold(bold.booleanValue());
        Boolean italic = parseBoolean(getIgnoreCase(spec, "italic"));
        if (italic != null) font.setItalic(italic.booleanValue());
        Boolean underline = parseBoolean(getIgnoreCase(spec, "underline"));
        if (underline != null) font.setUnderline(underline.booleanValue());
        Boolean strikeout = parseBoolean(getIgnoreCase(spec, "strikeout"));
        if (strikeout != null) font.setStrikeout(strikeout.booleanValue());
        Integer scale = asOptionalInt(getIgnoreCase(spec, "scale"));
        if (scale != null) font.setScale(scale.intValue());
    }

    private static Font resolveNamedFont(String text, Version version, IFontRegistry registry) {
        if (registry == null) {
            return null;
        }
        Version v = version != null ? version : Version.LATEST;
        int colon = text.indexOf(':');
        if (colon > 0) {
            String prefix = text.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String name = text.substring(colon + 1).trim();
            return switch (prefix) {
                case "sys", "system", "win", "windows" -> findCaseInsensitive(registry.getSystemFonts(v), name);
                case "style" -> findCaseInsensitive(registry.getStyleFonts(v), name);
                default -> registry.getFont(text, v);
            };
        }
        Font hit = findCaseInsensitive(registry.getSystemFonts(v), text);
        if (hit == null) hit = findCaseInsensitive(registry.getStyleFonts(v), text);
        if (hit == null) hit = registry.getFont(text, v);
        return hit;
    }

    private static Map<String, Object> serializeItem(
            DataCompositionConditionalAppearanceItem item,
            int index,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("index", Integer.valueOf(index));
        map.put("use", Boolean.valueOf(item.isUse()));
        Map<String, String> pres = FormDynamicListHelper.readPresentation(item.getPresentation());
        if (!pres.isEmpty()) {
            map.put("presentation", pres.size() == 1 && pres.containsKey("ru") ? pres.get("ru") : pres);
        }

        List<Map<String, Object>> selection = new ArrayList<>();
        if (item.getSelection() != null) {
            for (DataCompositionAppearanceField f : item.getSelection().getItems()) {
                if (f == null || f.getField() == null) continue;
                Map<String, Object> fm = new LinkedHashMap<>();
                fm.put("field", f.getField().getValue());
                if (!f.isUse()) fm.put("use", Boolean.FALSE);
                selection.add(fm);
            }
        }
        map.put("selection", selection);

        List<Map<String, Object>> filter = new ArrayList<>();
        if (item.getFilter() != null) {
            for (FilterItem fi : item.getFilter().getItems()) {
                if (fi != null) {
                    filter.add(serializeFilterItem(fi, version, colorRegistry, fontRegistry));
                }
            }
        }
        map.put("filter", filter);

        List<Map<String, Object>> appearance = new ArrayList<>();
        if (item.getAppearance() != null) {
            for (DataCompositionParameterValue pv : item.getAppearance().getItems()) {
                if (pv == null || pv.getParameter() == null) continue;
                Map<String, Object> pm = new LinkedHashMap<>();
                pm.put("parameter", pv.getParameter().getValue());
                pm.put("use", Boolean.valueOf(pv.isUse()));
                if (pv.getValues().size() == 1) {
                    pm.put("value", serializeValue(pv.getValues().get(0), version, colorRegistry, fontRegistry));
                } else if (!pv.getValues().isEmpty()) {
                    List<Object> vals = new ArrayList<>();
                    for (Value v : pv.getValues()) {
                        vals.add(serializeValue(v, version, colorRegistry, fontRegistry));
                    }
                    pm.put("values", vals);
                }
                appearance.add(pm);
            }
        }
        map.put("appearance", appearance);
        return map;
    }

    private static Map<String, Object> serializeFilterItem(
            FilterItem fi,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (fi instanceof DataCompositionFilterItemGroup g) {
            out.put("kind", "group");
            out.put("use", Boolean.valueOf(g.isUse()));
            out.put("groupType", g.getGroupType() != null ? g.getGroupType().getName() : "AND_GROUP");
            List<Map<String, Object>> children = new ArrayList<>();
            for (FilterItem child : g.getItems()) {
                if (child != null) children.add(serializeFilterItem(child, version, colorRegistry, fontRegistry));
            }
            out.put("items", children);
            return out;
        }
        if (fi instanceof DataCompositionFilterItem c) {
            out.put("kind", "comparison");
            out.put("use", Boolean.valueOf(c.isUse()));
            if (c.getLeft() != null) {
                out.put("left", serializeValue(c.getLeft(), version, colorRegistry, fontRegistry));
            }
            if (c.getComparisonType() != null) {
                out.put("comparisonType", c.getComparisonType().getLiteral());
            }
            if (c.getRight().size() == 1) {
                out.put("right", serializeValue(c.getRight().get(0), version, colorRegistry, fontRegistry));
            } else if (!c.getRight().isEmpty()) {
                List<Object> vals = new ArrayList<>();
                for (Value v : c.getRight()) {
                    vals.add(serializeValue(v, version, colorRegistry, fontRegistry));
                }
                out.put("right", vals);
            }
            return out;
        }
        out.put("kind", fi.eClass().getName());
        return out;
    }

    private static Map<String, Object> serializeValue(
            Value value,
            Version version,
            IColorRegistry colorRegistry,
            IFontRegistry fontRegistry) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (value == null || value instanceof NullValue) {
            out.put("type", "null");
            return out;
        }
        if (value instanceof UndefinedValue) {
            out.put("type", "undefined");
            return out;
        }
        if (value instanceof DataCompositionField f) {
            out.put("type", "field");
            out.put("value", f.getValue());
            return out;
        }
        if (value instanceof BooleanValue b) {
            out.put("type", "boolean");
            out.put("value", Boolean.valueOf(b.isValue()));
            return out;
        }
        if (value instanceof StringValue s) {
            out.put("type", "string");
            out.put("value", s.getValue());
            return out;
        }
        if (value instanceof NumberValue n) {
            out.put("type", "number");
            out.put("value", n.getValue());
            return out;
        }
        if (value instanceof LocalString ls) {
            out.put("type", "local_string");
            out.put("value", new LinkedHashMap<>(ls.getContent().map()));
            return out;
        }
        if (value instanceof ColorValue cv) {
            out.put("type", "color");
            out.put("value", describeColor(cv.getValue(), version, colorRegistry));
            return out;
        }
        if (value instanceof FontValue fv) {
            out.put("type", "font");
            out.putAll(describeFont(fv.getValue(), version, fontRegistry));
            return out;
        }
        out.put("type", value.eClass().getName());
        out.put("raw", String.valueOf(value));
        return out;
    }

    private static String describeColor(Color color, Version version, IColorRegistry registry) {
        if (color == null || color instanceof AutoColor) {
            return "auto";
        }
        Color target = color instanceof ColorRef cr && cr.getColor() != null ? cr.getColor() : color;
        if (target instanceof NamedElement ne && ne.getName() != null && !ne.getName().isBlank()) {
            String name = ne.getName();
            if (registry != null) {
                Version v = version != null ? version : Version.LATEST;
                if (findCaseInsensitive(registry.getWebColors(v), name) != null) return "web:" + name;
                if (findCaseInsensitive(registry.getSystemColors(v), name) != null) return "win:" + name;
                if (findCaseInsensitive(registry.getStyleColors(v), name) != null) return "style:" + name;
            }
            return name;
        }
        if (target instanceof ColorDef cd) {
            return "rgb(" + cd.getRed() + "," + cd.getGreen() + "," + cd.getBlue() + ")";
        }
        return "rgb(" + target.red() + "," + target.green() + "," + target.blue() + ")";
    }

    private static Map<String, Object> describeFont(Font font, Version version, IFontRegistry registry) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (font == null || font instanceof AutoFont) {
            out.put("ref", "auto");
            return out;
        }
        if (font instanceof FontRef fr) {
            if (fr.getFont() instanceof NamedElement ne && ne.getName() != null) {
                String name = ne.getName();
                String prefix = "";
                if (registry != null) {
                    Version v = version != null ? version : Version.LATEST;
                    if (findCaseInsensitive(registry.getSystemFonts(v), name) != null) prefix = "sys:";
                    else if (findCaseInsensitive(registry.getStyleFonts(v), name) != null) prefix = "style:";
                }
                out.put("ref", prefix + name);
            }
            if (fr.isSetFaceName()) out.put("faceName", fr.getFaceName());
            if (fr.isSetHeight()) out.put("height", Float.valueOf(fr.getHeight()));
            if (fr.isSetBold()) out.put("bold", Boolean.valueOf(fr.isBold()));
            if (fr.isSetItalic()) out.put("italic", Boolean.valueOf(fr.isItalic()));
            if (fr.isSetUnderline()) out.put("underline", Boolean.valueOf(fr.isUnderline()));
            if (fr.isSetStrikeout()) out.put("strikeout", Boolean.valueOf(fr.isStrikeout()));
            if (fr.isSetScale()) out.put("scale", Integer.valueOf(fr.getScale()));
            return out;
        }
        if (font instanceof FontDef fd) {
            if (fd.getFaceName() != null) out.put("faceName", fd.getFaceName());
            out.put("height", Float.valueOf(fd.getHeight()));
            if (fd.isBold()) out.put("bold", Boolean.TRUE);
            if (fd.isItalic()) out.put("italic", Boolean.TRUE);
            if (fd.isUnderline()) out.put("underline", Boolean.TRUE);
            if (fd.isStrikeout()) out.put("strikeout", Boolean.TRUE);
            if (fd.getScale() != 0) out.put("scale", Integer.valueOf(fd.getScale()));
            return out;
        }
        if (font instanceof NamedElement ne && ne.getName() != null) {
            out.put("ref", ne.getName());
        }
        return out;
    }

    private static DataCompositionComparisonType resolveComparisonType(String raw) {
        String norm = raw.replace("_", "").replace("-", "").trim().toLowerCase(Locale.ROOT);
        for (DataCompositionComparisonType t : DataCompositionComparisonType.VALUES) {
            if (t.getName().replace("_", "").toLowerCase(Locale.ROOT).equals(norm)
                    || t.getLiteral().replace("_", "").toLowerCase(Locale.ROOT).equals(norm)) {
                return t;
            }
        }
        throw new MetadataOperationException(
                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                "Unknown comparisonType: " + raw, false);
    }

    private static DataCompositionFilterItemsGroupType resolveGroupType(String raw) {
        String norm = raw.replace("_", "").replace("-", "").trim().toLowerCase(Locale.ROOT);
        if ("and".equals(norm) || "andgroup".equals(norm)) return DataCompositionFilterItemsGroupType.AND_GROUP;
        if ("or".equals(norm) || "orgroup".equals(norm)) return DataCompositionFilterItemsGroupType.OR_GROUP;
        if ("not".equals(norm) || "notgroup".equals(norm)) return DataCompositionFilterItemsGroupType.NOT_GROUP;
        throw new MetadataOperationException(
                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                "Unknown groupType: " + raw + " (expected AndGroup, OrGroup, NotGroup)", false);
    }

    private static <T> T tryResolveService(Class<T> type) {
        try {
            Bundle bundle = FrameworkUtil.getBundle(FormConditionalAppearanceHelper.class);
            BundleContext ctx = bundle != null ? bundle.getBundleContext() : null;
            if (ctx != null) {
                ServiceReference<T> ref = ctx.getServiceReference(type);
                if (ref != null) {
                    T svc = ctx.getService(ref);
                    if (svc != null) {
                        return svc;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Fall through to Guice injector lookup
        }
        try {
            Object injector = EdtPluginInjectorLocator.formInjector();
            T svc = EdtPluginInjectorLocator.service(injector, type);
            if (svc != null) {
                return svc;
            }
        } catch (RuntimeException ignored) {
            // Registry unavailable in headless test
        }
        return null;
    }

    private static <V> V findCaseInsensitive(Map<String, V> map, String key) {
        if (map == null || key == null) return null;
        V direct = map.get(key);
        if (direct != null) return direct;
        for (Map.Entry<String, V> e : map.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String presentationSummary(DataCompositionConditionalAppearanceItem item) {
        Map<String, String> p = FormDynamicListHelper.readPresentation(item.getPresentation());
        if (p.containsKey("ru")) return p.get("ru");
        return p.isEmpty() ? "(unnamed)" : p.values().iterator().next();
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

    private static Integer asOptionalInt(Object value) {
        if (value == null) return null;
        if (value instanceof Number n) return Integer.valueOf(n.intValue());
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Integer.valueOf(Integer.parseInt(s.trim()));
            } catch (NumberFormatException e) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Expected integer, got: " + s, false);
            }
        }
        return null;
    }
}

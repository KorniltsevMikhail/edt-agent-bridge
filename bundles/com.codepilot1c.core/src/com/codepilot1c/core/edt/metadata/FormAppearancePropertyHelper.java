// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.metadata;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceReference;

import com._1c.g5.v8.dt.mcore.AutoFont;
import com._1c.g5.v8.dt.mcore.DuallyNamedElement;
import com._1c.g5.v8.dt.mcore.Font;
import com._1c.g5.v8.dt.mcore.FontDef;
import com._1c.g5.v8.dt.mcore.FontRef;
import com._1c.g5.v8.dt.mcore.McoreFactory;
import com._1c.g5.v8.dt.mcore.MutableFont;
import com._1c.g5.v8.dt.mcore.NamedElement;
import com._1c.g5.v8.dt.mcore.Picture;
import com._1c.g5.v8.dt.mcore.PictureRef;
import com._1c.g5.v8.dt.metadata.mdclass.CommonPicture;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.StyleItem;
import com._1c.g5.v8.dt.platform.registries.IFontRegistry;
import com._1c.g5.v8.dt.platform.registries.ISystemPictureRegistry;
import com._1c.g5.v8.dt.platform.version.Version;

/**
 * Native EDT EMF parser and inspector for managed form item {@link Font} and {@link Picture}
 * properties (currently used for {@code Button.font} and {@code Button.picture}).
 */
final class FormAppearancePropertyHelper {

    private FormAppearancePropertyHelper() {
    }

    static Font parseFont(
            Object value,
            Configuration configuration,
            Version version,
            boolean strictResolution) {
        return parseFont(value, configuration, version, tryResolveService(IFontRegistry.class), strictResolution);
    }

    static Font parseFont(
            Object value,
            Configuration configuration,
            Version version,
            IFontRegistry fontRegistry,
            boolean strictResolution) {
        if (value == null) {
            return null;
        }
        if (value instanceof Font existingFont) {
            return existingFont;
        }
        if (value instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            if ("auto".equalsIgnoreCase(trimmed)) {
                return McoreFactory.eINSTANCE.createAutoFont();
            }
            return buildFontRef(trimmed, Map.of(), configuration, version, fontRegistry, strictResolution);
        }
        if (value instanceof Map<?, ?> rawMap) {
            if (rawMap.isEmpty()) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Button font object must not be empty (provide ref/kind or font attributes such as faceName, height, bold, italic, underline, strikeout, scale)",
                        false);
            }
            Map<String, Object> spec = normalizeFontSpecMap(rawMap);
            String refText = extractOptionalString(spec, "ref");
            String kind = extractOptionalString(spec, "kind");

            if ("auto".equalsIgnoreCase(refText)) {
                AutoFont autoFont = McoreFactory.eINSTANCE.createAutoFont();
                applyFontAttributes(autoFont, spec);
                return autoFont;
            }
            if (refText != null) {
                if (kind != null && !matchesKind(kind, "ref", "fontref")) {
                    throw new MetadataOperationException(
                            MetadataOperationCode.INVALID_PROPERTY_VALUE,
                            "Font kind '" + kind + "' conflicts with ref '" + refText + "'", false);
                }
                return buildFontRef(refText, spec, configuration, version, fontRegistry, strictResolution);
            }
            if (kind != null) {
                if (matchesKind(kind, "auto", "autofont")) {
                    AutoFont autoFont = McoreFactory.eINSTANCE.createAutoFont();
                    applyFontAttributes(autoFont, spec);
                    return autoFont;
                }
                if (matchesKind(kind, "ref", "fontref")) {
                    throw new MetadataOperationException(
                            MetadataOperationCode.INVALID_PROPERTY_VALUE,
                            "FontRef specification requires 'ref' or 'font' reference", false);
                }
                if (!matchesKind(kind, "def", "fontdef", "absolute")) {
                    throw new MetadataOperationException(
                            MetadataOperationCode.INVALID_PROPERTY_VALUE,
                            "Unsupported font kind: " + kind + " (expected auto, ref, or def)", false);
                }
            }
            FontDef fontDef = McoreFactory.eINSTANCE.createFontDef();
            applyFontAttributes(fontDef, spec);
            return fontDef;
        }
        throw new MetadataOperationException(
                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                "Button font expects a font reference string, font object, or null", false);
    }

    static Picture parsePicture(
            Object value,
            Configuration configuration,
            Function<String, CommonPicture> commonPictureResolver,
            Version version,
            boolean strictResolution) {
        return parsePicture(
                value,
                configuration,
                commonPictureResolver,
                version,
                tryResolveService(ISystemPictureRegistry.class),
                strictResolution);
    }

    static Picture parsePicture(
            Object value,
            Configuration configuration,
            Function<String, CommonPicture> commonPictureResolver,
            Version version,
            ISystemPictureRegistry systemPictureRegistry,
            boolean strictResolution) {
        if (value == null) {
            return null;
        }
        if (value instanceof Picture existingPicture) {
            return existingPicture;
        }
        Object rawValue = value;
        if (value instanceof Map<?, ?> rawMap) {
            if (rawMap.isEmpty()) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Button picture object must not be empty (expected {ref: 'CommonPicture.<Name>|StdPicture.<Name>'})",
                        false);
            }
            Object extracted = null;
            boolean foundKey = false;
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                String key = entry.getKey() == null ? "" : String.valueOf(entry.getKey()).trim();
                String norm = normalizeKey(key);
                if ("ref".equals(norm) || "picture".equals(norm) || "name".equals(norm)) {
                    if (foundKey) {
                        throw new MetadataOperationException(
                                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                                "Button picture object must specify only one reference key", false);
                    }
                    extracted = entry.getValue();
                    foundKey = true;
                } else {
                    throw new MetadataOperationException(
                            MetadataOperationCode.INVALID_PROPERTY_VALUE,
                            "Unknown button picture property: " + key, false);
                }
            }
            if (!foundKey) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Button picture object requires 'ref' or 'picture'", false);
            }
            rawValue = extracted;
            if (rawValue == null) {
                return null;
            }
        }
        if (!(rawValue instanceof String rawText)) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Button picture expects CommonPicture.<Name>, StdPicture.<Name>, {ref: '...'}, or null", false);
        }
        String trimmed = rawText.trim();
        if (trimmed.isEmpty()) {
            return null;
        }

        int dot = trimmed.indexOf('.');
        if (dot <= 0 || dot == trimmed.length() - 1) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Button picture must be CommonPicture.<Name> or StdPicture.<Name> (got: " + trimmed + ")", false);
        }
        String prefix = trimmed.substring(0, dot).trim().toLowerCase(Locale.ROOT);
        String name = trimmed.substring(dot + 1).trim();
        if (!MetadataNameValidator.isValidName(name)) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Invalid button picture name: " + trimmed, false);
        }

        if ("commonpicture".equals(prefix) || "общаякартинка".equals(prefix)) {
            String canonicalFqn = "CommonPicture." + name;
            CommonPicture resolved = resolveCommonPicture(canonicalFqn, name, configuration, commonPictureResolver);
            if (resolved != null) {
                PictureRef ref = McoreFactory.eINSTANCE.createPictureRef();
                ref.setPicture(resolved);
                return ref;
            }
            if (!strictResolution && configuration == null && commonPictureResolver == null) {
                return McoreFactory.eINSTANCE.createPictureRef();
            }
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Common picture is unavailable: " + canonicalFqn, false);
        }

        if ("stdpicture".equals(prefix) || "библиотекакартинок".equals(prefix) || "стандартнаякартинка".equals(prefix)) {
            if (systemPictureRegistry != null) {
                Picture resolved = resolveStandardPicture(name, version, systemPictureRegistry);
                if (resolved == null) {
                    throw new MetadataOperationException(
                            MetadataOperationCode.INVALID_PROPERTY_VALUE,
                            "Unknown standard 1C picture: StdPicture." + name, false);
                }
                PictureRef ref = McoreFactory.eINSTANCE.createPictureRef();
                ref.setPicture(resolved);
                return ref;
            }
            if (!strictResolution) {
                return McoreFactory.eINSTANCE.createPictureRef();
            }
            throw new MetadataOperationException(
                    MetadataOperationCode.EDT_SERVICE_UNAVAILABLE,
                    "Standard picture registry is unavailable to resolve StdPicture." + name, false);
        }

        throw new MetadataOperationException(
                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                "Unsupported button picture prefix '" + trimmed.substring(0, dot)
                        + "' (use CommonPicture.<Name> or StdPicture.<Name>)",
                false);
    }

    static Map<String, Object> describeFont(Font font, Version version) {
        return describeFont(font, version, tryResolveService(IFontRegistry.class));
    }

    static Map<String, Object> describeFont(Font font, Version version, IFontRegistry fontRegistry) {
        if (font == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (font instanceof AutoFont af) {
            out.put("ref", "auto");
            if (af.isSetFaceName()) out.put("faceName", af.getFaceName());
            if (af.isSetHeight()) out.put("height", Float.valueOf(af.getHeight()));
            if (af.isSetBold()) out.put("bold", Boolean.valueOf(af.isBold()));
            if (af.isSetItalic()) out.put("italic", Boolean.valueOf(af.isItalic()));
            if (af.isSetUnderline()) out.put("underline", Boolean.valueOf(af.isUnderline()));
            if (af.isSetStrikeout()) out.put("strikeout", Boolean.valueOf(af.isStrikeout()));
            if (af.isSetScale()) out.put("scale", Integer.valueOf(af.getScale()));
            return out;
        }
        if (font instanceof FontRef fr) {
            String refName = formatReferencedFont(fr.getFont(), version, fontRegistry);
            if (refName != null) {
                out.put("ref", refName);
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
            if (fd.getFaceName() != null && !fd.getFaceName().isBlank()) out.put("faceName", fd.getFaceName());
            if (fd.getHeight() != 0f) out.put("height", Float.valueOf(fd.getHeight()));
            if (fd.isBold()) out.put("bold", Boolean.TRUE);
            if (fd.isItalic()) out.put("italic", Boolean.TRUE);
            if (fd.isUnderline()) out.put("underline", Boolean.TRUE);
            if (fd.isStrikeout()) out.put("strikeout", Boolean.TRUE);
            if (fd.getScale() != 0) out.put("scale", Integer.valueOf(fd.getScale()));
            return out;
        }
        String refName = formatReferencedFont(font, version, fontRegistry);
        if (refName != null) {
            out.put("ref", refName);
        }
        return out;
    }

    static String describePicture(Picture picture) {
        if (picture == null) {
            return null;
        }
        Picture target = picture instanceof PictureRef ref && ref.getPicture() != null ? ref.getPicture() : picture;
        if (target instanceof CommonPicture cp && cp.getName() != null && !cp.getName().isBlank()) {
            return "CommonPicture." + cp.getName();
        }
        if (target instanceof DuallyNamedElement dne && dne.getName() != null && !dne.getName().isBlank()) {
            if (target.eClass() != null && "PlatformPicture".equals(target.eClass().getName())) {
                return "StdPicture." + dne.getName();
            }
            return dne.getName();
        }
        if (target instanceof NamedElement ne && ne.getName() != null && !ne.getName().isBlank()) {
            return ne.getName();
        }
        return target.eClass() != null ? target.eClass().getName() : String.valueOf(target);
    }

    private static Font buildFontRef(
            String refText,
            Map<String, Object> spec,
            Configuration configuration,
            Version version,
            IFontRegistry fontRegistry,
            boolean strictResolution) {
        Font base = resolveNamedFont(refText, configuration, version, fontRegistry);
        if (base == null) {
            if (!strictResolution && fontRegistry == null && configuration == null) {
                AutoFont draft = McoreFactory.eINSTANCE.createAutoFont();
                applyFontAttributes(draft, spec);
                return draft;
            }
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Unknown 1C font reference: " + refText
                            + " (use e.g. Style.NormalTextFont, System.DefaultGUIFont, style:..., sys:..., StyleItem.<Name>, or auto)",
                    false);
        }
        FontRef ref = McoreFactory.eINSTANCE.createFontRef();
        ref.setFont(base);
        applyFontAttributes(ref, spec);
        return ref;
    }

    private static Map<String, Object> normalizeFontSpecMap(Map<?, ?> rawMap) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
            String rawKey = entry.getKey() == null ? "" : String.valueOf(entry.getKey()).trim();
            if (rawKey.isEmpty()) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Button font property key must not be blank", false);
            }
            String canonical = switch (normalizeKey(rawKey)) {
                case "ref", "font", "name" -> "ref";
                case "kind", "type" -> "kind";
                case "facename" -> "faceName";
                case "height", "size" -> "height";
                case "bold" -> "bold";
                case "italic" -> "italic";
                case "underline" -> "underline";
                case "strikeout" -> "strikeout";
                case "scale" -> "scale";
                default -> throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Unknown button font property: " + rawKey, false);
            };
            if (normalized.containsKey(canonical)) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Duplicate button font property: " + rawKey, false);
            }
            normalized.put(canonical, entry.getValue());
        }
        return normalized;
    }

    private static void applyFontAttributes(MutableFont font, Map<String, Object> spec) {
        if (spec.containsKey("faceName")) {
            Object raw = spec.get("faceName");
            if (raw != null && !(raw instanceof String)) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Font faceName expects a string", false);
            }
            String faceName = raw == null ? null : ((String) raw).trim();
            if (faceName != null && !faceName.isEmpty()) {
                font.setFaceName(faceName);
            }
        }
        if (spec.containsKey("height") && spec.get("height") != null) {
            font.setHeight(requireFontFloat(spec.get("height"), "height"));
        }
        if (spec.containsKey("bold") && spec.get("bold") != null) {
            font.setBold(requireBoolean(spec.get("bold"), "bold"));
        }
        if (spec.containsKey("italic") && spec.get("italic") != null) {
            font.setItalic(requireBoolean(spec.get("italic"), "italic"));
        }
        if (spec.containsKey("underline") && spec.get("underline") != null) {
            font.setUnderline(requireBoolean(spec.get("underline"), "underline"));
        }
        if (spec.containsKey("strikeout") && spec.get("strikeout") != null) {
            font.setStrikeout(requireBoolean(spec.get("strikeout"), "strikeout"));
        }
        if (spec.containsKey("scale") && spec.get("scale") != null) {
            int scale = requirePositiveInt(spec.get("scale"), "scale");
            font.setScale(scale);
        }
    }

    private static Font resolveNamedFont(
            String text,
            Configuration configuration,
            Version version,
            IFontRegistry registry) {
        String trimmed = text.trim();
        int sep = findPrefixSeparator(trimmed);
        if (sep > 0) {
            String prefix = trimmed.substring(0, sep).trim().toLowerCase(Locale.ROOT);
            String name = trimmed.substring(sep + 1).trim();
            if (name.isEmpty()) {
                return null;
            }
            if ("styleitem".equals(prefix) || "элементстиля".equals(prefix)) {
                return resolveStyleItemFont(configuration, name);
            }
            Version v = version != null ? version : Version.LATEST;
            if ("style".equals(prefix) || "стиль".equals(prefix)) {
                Font platformStyle = registry == null ? null : findFontInMap(registry.getStyleFonts(v), "Style.", name);
                if (platformStyle != null) {
                    return platformStyle;
                }
                return resolveStyleItemFont(configuration, name);
            }
            if ("sys".equals(prefix) || "system".equals(prefix) || "win".equals(prefix)
                    || "windows".equals(prefix) || "система".equals(prefix)) {
                return registry == null ? null : findFontInMap(registry.getSystemFonts(v), "System.", name);
            }
            return registry == null ? null : registry.getFont(trimmed, v);
        }

        Version v = version != null ? version : Version.LATEST;
        if (registry != null) {
            Font direct = registry.getFont(trimmed, v);
            if (direct != null) {
                return direct;
            }
            Font style = findFontInMap(registry.getStyleFonts(v), "Style.", trimmed);
            if (style != null) {
                return style;
            }
            Font sys = findFontInMap(registry.getSystemFonts(v), "System.", trimmed);
            if (sys != null) {
                return sys;
            }
        }
        return resolveStyleItemFont(configuration, trimmed);
    }

    private static Font resolveStyleItemFont(Configuration configuration, String name) {
        if (configuration == null || name == null || name.isBlank()) {
            return null;
        }
        for (StyleItem item : configuration.getStyleItems()) {
            if (item == null || item.getName() == null || !name.equalsIgnoreCase(item.getName())) {
                continue;
            }
            if (item.getAppearanceItem() instanceof Font styleFont) {
                return styleFont;
            }
        }
        return null;
    }

    private static Font findFontInMap(Map<String, Font> map, String expectedPrefix, String name) {
        if (map == null || map.isEmpty() || name == null || name.isBlank()) {
            return null;
        }
        String prefixed = expectedPrefix + name;
        Font exact = map.get(prefixed);
        if (exact != null) {
            return exact;
        }
        Font bareExact = map.get(name);
        if (bareExact != null) {
            return bareExact;
        }
        for (Map.Entry<String, Font> entry : map.entrySet()) {
            String key = entry.getKey();
            Font candidate = entry.getValue();
            if (key != null && (key.equalsIgnoreCase(prefixed) || key.equalsIgnoreCase(name))) {
                return candidate;
            }
            if (candidate instanceof DuallyNamedElement dne) {
                if ((dne.getName() != null && dne.getName().equalsIgnoreCase(name))
                        || (dne.getNameRu() != null && dne.getNameRu().equalsIgnoreCase(name))) {
                    return candidate;
                }
            } else if (candidate instanceof NamedElement ne
                    && ne.getName() != null && ne.getName().equalsIgnoreCase(name)) {
                return candidate;
            }
        }
        return null;
    }

    private static String formatReferencedFont(Font base, Version version, IFontRegistry registry) {
        if (base == null) {
            return null;
        }
        if (base.eContainer() instanceof StyleItem styleItem && styleItem.getName() != null) {
            return "StyleItem." + styleItem.getName();
        }
        Version v = version != null ? version : Version.LATEST;
        if (registry != null) {
            String styleKey = findFontKey(registry.getStyleFonts(v), base, "Style.");
            if (styleKey != null) {
                return styleKey;
            }
            String sysKey = findFontKey(registry.getSystemFonts(v), base, "System.");
            if (sysKey != null) {
                return sysKey;
            }
        }
        if (base instanceof NamedElement ne && ne.getName() != null && !ne.getName().isBlank()) {
            return ne.getName();
        }
        return null;
    }

    private static String findFontKey(Map<String, Font> map, Font target, String prefix) {
        if (map == null || map.isEmpty() || target == null) {
            return null;
        }
        String targetName = target instanceof NamedElement ne ? ne.getName() : null;
        for (Map.Entry<String, Font> entry : map.entrySet()) {
            Font candidate = entry.getValue();
            if (candidate == target || (targetName != null && candidate instanceof NamedElement ne
                    && targetName.equalsIgnoreCase(ne.getName()))) {
                String key = entry.getKey();
                if (key == null || key.isBlank()) {
                    continue;
                }
                return key.contains(".") ? key : prefix + key;
            }
        }
        return null;
    }

    private static CommonPicture resolveCommonPicture(
            String canonicalFqn,
            String name,
            Configuration configuration,
            Function<String, CommonPicture> commonPictureResolver) {
        if (commonPictureResolver != null) {
            CommonPicture resolved = commonPictureResolver.apply(canonicalFqn);
            if (resolved != null && !resolved.eIsProxy()) {
                return resolved;
            }
        }
        if (configuration != null) {
            for (CommonPicture picture : configuration.getCommonPictures()) {
                if (picture != null && !picture.eIsProxy()
                        && picture.getName() != null && name.equalsIgnoreCase(picture.getName())) {
                    return picture;
                }
            }
        }
        return null;
    }

    private static Picture resolveStandardPicture(
            String name,
            Version version,
            ISystemPictureRegistry registry) {
        Version v = version != null ? version : Version.LATEST;
        Picture direct = registry.getPicture("StdPicture." + name, v);
        if (direct != null) {
            return direct;
        }
        Picture bare = registry.getPicture(name, v);
        if (bare != null) {
            return bare;
        }
        Collection<Picture> all = registry.getAllPictures(v);
        if (all == null) {
            return null;
        }
        for (Picture candidate : all) {
            if (candidate instanceof DuallyNamedElement dne) {
                if ((dne.getName() != null && dne.getName().equalsIgnoreCase(name))
                        || (dne.getNameRu() != null && dne.getNameRu().equalsIgnoreCase(name))) {
                    return candidate;
                }
            } else if (candidate instanceof NamedElement ne
                    && ne.getName() != null && ne.getName().equalsIgnoreCase(name)) {
                return candidate;
            }
        }
        return null;
    }

    private static int findPrefixSeparator(String text) {
        int colon = text.indexOf(':');
        int dot = text.indexOf('.');
        if (colon > 0 && dot > 0) {
            return Math.min(colon, dot);
        }
        return Math.max(colon, dot);
    }

    private static String extractOptionalString(Map<String, Object> spec, String key) {
        if (!spec.containsKey(key) || spec.get(key) == null) {
            return null;
        }
        Object raw = spec.get(key);
        if (!(raw instanceof String text)) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Font property '" + key + "' expects a string", false);
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean matchesKind(String actual, String... expected) {
        String norm = normalizeKey(actual);
        for (String candidate : expected) {
            if (norm.equals(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static float requireFontFloat(Object value, String fieldName) {
        float parsed;
        if (value instanceof Number n) {
            double d = n.doubleValue();
            if (!Double.isFinite(d)) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Font " + fieldName + " must be a finite number", false);
            }
            parsed = (float) d;
        } else if (value instanceof String s && !s.isBlank()) {
            try {
                parsed = Float.parseFloat(s.trim());
                if (!Float.isFinite(parsed)) {
                    throw new NumberFormatException("non-finite");
                }
            } catch (NumberFormatException e) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Font " + fieldName + " expects a positive number, got: " + s, false);
            }
        } else {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Font " + fieldName + " expects a positive number", false);
        }
        if (parsed <= 0f) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Font " + fieldName + " must be greater than 0", false);
        }
        return parsed;
    }

    private static int requirePositiveInt(Object value, String fieldName) {
        int parsed;
        if (value instanceof Number n) {
            try {
                parsed = new BigDecimal(n.toString()).intValueExact();
            } catch (ArithmeticException | NumberFormatException e) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Font " + fieldName + " expects an integer", false);
            }
        } else if (value instanceof String s && !s.isBlank()) {
            try {
                parsed = Integer.parseInt(s.trim());
            } catch (NumberFormatException e) {
                throw new MetadataOperationException(
                        MetadataOperationCode.INVALID_PROPERTY_VALUE,
                        "Font " + fieldName + " expects an integer, got: " + s, false);
            }
        } else {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Font " + fieldName + " expects an integer", false);
        }
        if (parsed <= 0) {
            throw new MetadataOperationException(
                    MetadataOperationCode.INVALID_PROPERTY_VALUE,
                    "Font " + fieldName + " must be greater than 0", false);
        }
        return parsed;
    }

    private static boolean requireBoolean(Object value, String fieldName) {
        if (value instanceof Boolean b) {
            return b.booleanValue();
        }
        if (value instanceof String s) {
            String trimmed = s.trim();
            if ("true".equalsIgnoreCase(trimmed)) {
                return true;
            }
            if ("false".equalsIgnoreCase(trimmed)) {
                return false;
            }
        }
        throw new MetadataOperationException(
                MetadataOperationCode.INVALID_PROPERTY_VALUE,
                "Font " + fieldName + " expects a boolean value", false);
    }

    private static String normalizeKey(String key) {
        return key.replace("_", "").replace("-", "").trim().toLowerCase(Locale.ROOT);
    }

    private static <T> T tryResolveService(Class<T> type) {
        try {
            Bundle bundle = FrameworkUtil.getBundle(FormAppearancePropertyHelper.class);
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
}

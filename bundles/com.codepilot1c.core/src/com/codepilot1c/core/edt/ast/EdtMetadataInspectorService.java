package com.codepilot1c.core.edt.ast;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IProject;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.util.EcoreUtil;

import com._1c.g5.v8.bm.core.BmUriUtil;
import com._1c.g5.v8.bm.core.IBmObject;
import com._1c.g5.v8.bm.core.IBmTransaction;
import com._1c.g5.v8.dt.core.platform.IConfigurationProvider;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.Cube;
import com._1c.g5.v8.dt.metadata.mdclass.DimensionTable;
import com._1c.g5.v8.dt.metadata.mdclass.ExternalDataSource;
import com._1c.g5.v8.dt.metadata.mdclass.MdObject;
import com._1c.g5.v8.dt.metadata.mdclass.Subsystem;
import com._1c.g5.v8.dt.metadata.mdclass.Table;
import com.codepilot1c.core.edt.BmObjectHelper;
import com.codepilot1c.core.edt.metadata.MetadataConfigurationCollections;
import com.codepilot1c.core.edt.metadata.MetadataKind;
import com.codepilot1c.core.edt.metadata.MetadataOperationException;

/**
 * Metadata inspection service using EDT configuration model and EMF reflection.
 */
public class EdtMetadataInspectorService {

    private final EdtServiceGateway gateway;
    private final ProjectReadinessChecker readinessChecker;
    private final ThreadLocal<IBmTransaction> activeReadTransaction = new ThreadLocal<>();

    public EdtMetadataInspectorService(EdtServiceGateway gateway, ProjectReadinessChecker readinessChecker) {
        this.gateway = gateway;
        this.readinessChecker = readinessChecker;
    }

    public MetadataDetailsResult getMetadataDetails(MetadataDetailsRequest req) {
        req.validate();
        return executeRead(req.getProjectName(), () -> doGetMetadataDetails(req));
    }

    MetadataDetailsResult doGetMetadataDetails(MetadataDetailsRequest req) {
        return doGetMetadataDetails(req, activeReadTransaction.get());
    }

    MetadataDetailsResult doGetMetadataDetails(MetadataDetailsRequest req, IBmTransaction tx) {
        IProject project = gateway.resolveProject(req.getProjectName());
        readinessChecker.ensureReady(project);

        IConfigurationProvider provider = gateway.getConfigurationProvider();
        Configuration config = provider.getConfiguration(project);
        if (config == null) {
            throw new EdtAstException(EdtAstErrorCode.EDT_SERVICE_UNAVAILABLE,
                    "Configuration is unavailable for project", false); //$NON-NLS-1$
        }
        if (tx != null) {
            try {
                Configuration txConfig = tx.toTransactionObject(config);
                if (txConfig != null) {
                    config = txConfig;
                }
            } catch (RuntimeException ignored) {
                // Keep original configuration handle when read transaction mapping is unavailable.
            }
        }

        List<MetadataNode> nodes = new ArrayList<>();
        for (String fqn : req.getObjectFqns()) {
            MdObject obj = findMdObjectByFqn(config, fqn, tx);
            if (obj == null) {
                MetadataNode missing = new MetadataNode()
                        .setType("MdObject") //$NON-NLS-1$
                        .setName(fqn)
                        .setPath(fqn)
                        .setFormatStyle(MetadataNode.FormatStyle.SIMPLE_VALUE)
                        .putProperty("exists", Boolean.FALSE) //$NON-NLS-1$
                        .putProperty("message", "Object not found"); //$NON-NLS-1$ //$NON-NLS-2$
                nodes.add(missing);
                continue;
            }
            nodes.add(inspectEObject(obj, fqn, req.isFull(), 0, tx));
        }

        return new MetadataDetailsResult(req.getProjectName(), "edt_emf", nodes); //$NON-NLS-1$
    }

    private <T> T executeRead(String projectName, ReadOnlyTask<T> task) {
        IProject project = gateway.resolveProject(projectName);
        if (project == null) {
            return task.execute();
        }
        try {
            return gateway.getBmModelManager().executeReadOnlyTask(project, tx -> {
                IBmTransaction previous = activeReadTransaction.get();
                activeReadTransaction.set(tx);
                try {
                    return task.execute();
                } finally {
                    if (previous != null) {
                        activeReadTransaction.set(previous);
                    } else {
                        activeReadTransaction.remove();
                    }
                }
            });
        } catch (EdtAstException e) {
            if (e.getCode() == EdtAstErrorCode.EDT_SERVICE_UNAVAILABLE) {
                return task.execute();
            }
            throw e;
        } catch (RuntimeException e) {
            throw new EdtAstException(
                    EdtAstErrorCode.EDT_SERVICE_UNAVAILABLE,
                    "Failed to execute metadata inspection read transaction: " + e.getMessage(), //$NON-NLS-1$
                    true,
                    e);
        }
    }

    private MetadataNode inspectEObject(EObject object, String path, boolean full, int depth, IBmTransaction tx) {
        MetadataNode node = new MetadataNode()
                .setType(object.eClass().getName())
                .setName(getObjectName(object))
                .setPath(path);

        for (EStructuralFeature feature : object.eClass().getEAllStructuralFeatures()) {
            if (feature.isDerived() || feature.isTransient() || feature.isVolatile()) {
                continue;
            }
            Object value = object.eGet(feature);
            if (value == null) {
                continue;
            }

            if (feature instanceof EReference ref && ref.isContainment()) {
                if (isStringMapContainment(ref) && value instanceof Collection<?> collection) {
                    Map<String, String> localized = extractStringMapEntries(collection);
                    if (!localized.isEmpty()) {
                        node.putProperty(feature.getName(), localized);
                    }
                    continue;
                }
                if (!full || depth >= 2) {
                    continue;
                }
                if (ref.isMany() && value instanceof Collection<?> collection) {
                    for (Object item : collection) {
                        if (item instanceof EObject child) {
                            node.addChild(inspectEObject(child, path + "." + feature.getName(), full, depth + 1, tx)); //$NON-NLS-1$
                        }
                    }
                } else if (value instanceof EObject child) {
                    node.addChild(inspectEObject(child, path + "." + feature.getName(), full, depth + 1, tx)); //$NON-NLS-1$
                }
                continue;
            }

            if (value instanceof Collection<?> collection) {
                node.putProperty(feature.getName(), formatCollectionValue(collection, object, tx));
            } else {
                node.putProperty(feature.getName(), formatScalarValue(value, object, tx));
            }
        }

        node.setFormatStyle(EObjectInspector.chooseFormatStyle(node));
        return node;
    }

    private String getObjectName(EObject object) {
        try {
            EStructuralFeature nameFeature = object.eClass().getEStructuralFeature("name"); //$NON-NLS-1$
            if (nameFeature != null) {
                Object value = object.eGet(nameFeature);
                if (value != null && !String.valueOf(value).isBlank()) {
                    return String.valueOf(value);
                }
            }
        } catch (Exception e) {
            // Ignore and fallback to class name.
        }
        return object.eClass().getName();
    }

    private static final String[] CHILD_CLASS_SUFFIXES = {
            "Attribute", "TabularSection", "Command", "Form", "Template", //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
            "Dimension", "Resource", "Requisite", "EnumValue", "URLTemplate", "Method", "Operation", //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$ //$NON-NLS-7$
            "Field", "Function", "DimensionTable", "Table", "Cube" //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
    };

    private MdObject findMdObjectByFqn(Configuration config, String fqn, IBmTransaction tx) {
        if (fqn == null || fqn.isBlank()) {
            return null;
        }
        String[] parts = fqn.trim().split("\\."); //$NON-NLS-1$
        if (parts.length < 2) {
            return null;
        }
        MdObject current = findTopLevelObject(config, parts[0], parts[1]);
        if (current != null) {
            // Walk nested marker/name pairs, e.g. Document.Foo.Attribute.Bar or ExternalDataSource.X.Table.Y.
            for (int i = 2; i + 1 < parts.length; i += 2) {
                current = findChildObject(current, parts[i], parts[i + 1], tx);
                if (current == null) {
                    break;
                }
            }
            if (current != null && parts.length % 2 == 0) {
                return current;
            }
        }
        return findMdObjectByBmTopFallback(parts, tx);
    }

    private MdObject findMdObjectByBmTopFallback(String[] parts, IBmTransaction tx) {
        if (tx == null || parts.length < 2 || parts.length % 2 != 0) {
            return null;
        }
        String[] canonicalParts = canonicalizeFqnParts(parts);
        for (int prefixLen = canonicalParts.length; prefixLen >= 2; prefixLen -= 2) {
            String prefixFqn = joinPrefix(canonicalParts, prefixLen);
            MdObject bmTop = lookupBmTopObject(tx, prefixFqn);
            if (bmTop == null || bmTop.eIsProxy()) {
                continue;
            }
            MdObject current = bmTop;
            boolean ok = true;
            for (int i = prefixLen; i + 1 < parts.length; i += 2) {
                current = findChildObject(current, parts[i], parts[i + 1], tx);
                if (current == null) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                return current;
            }
        }
        return null;
    }

    private MdObject lookupBmTopObject(IBmTransaction tx, String fqn) {
        if (tx == null || fqn == null || fqn.isBlank()) {
            return null;
        }
        try {
            IBmObject exact = tx.getTopObjectByFqn(fqn);
            if (exact instanceof MdObject md && !md.eIsProxy()) {
                return md;
            }
        } catch (RuntimeException ignored) {
            // Fall through to case-insensitive lookup.
        }
        try {
            Iterator<IBmObject> it = tx.getTopObjectsByFqnIgnoreCase(fqn);
            if (it != null) {
                while (it.hasNext()) {
                    IBmObject candidate = it.next();
                    if (candidate instanceof MdObject md && !md.eIsProxy()) {
                        return md;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Ignore when transaction mock/runtime does not support ignore-case lookup.
        }
        return null;
    }

    private String[] canonicalizeFqnParts(String[] parts) {
        String[] out = new String[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i] == null ? "" : parts[i].trim(); //$NON-NLS-1$
            if (i == 0) {
                try {
                    out[i] = MetadataKind.fromString(part).getFqnPrefix();
                } catch (MetadataOperationException e) {
                    out[i] = part;
                }
            } else if (i % 2 == 0) {
                out[i] = canonicalizeChildMarker(part);
            } else {
                out[i] = part;
            }
        }
        return out;
    }

    private String canonicalizeChildMarker(String marker) {
        String normalized = normalizeToken(marker);
        if (isSubsystemMarker(normalized)) {
            return "Subsystem"; //$NON-NLS-1$
        }
        if (isTableMarker(normalized)) {
            return "Table"; //$NON-NLS-1$
        }
        if (isCubeMarker(normalized)) {
            return "Cube"; //$NON-NLS-1$
        }
        if (isDimensionTableMarker(normalized)) {
            return "DimensionTable"; //$NON-NLS-1$
        }
        if (isFunctionMarker(normalized)) {
            return "Function"; //$NON-NLS-1$
        }
        if (isFieldMarker(normalized)) {
            return "Field"; //$NON-NLS-1$
        }
        if (isDimensionMarker(normalized)) {
            return "Dimension"; //$NON-NLS-1$
        }
        if (isResourceMarker(normalized)) {
            return "Resource"; //$NON-NLS-1$
        }
        return marker;
    }

    private String joinPrefix(String[] parts, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            if (i > 0) {
                sb.append('.');
            }
            sb.append(parts[i]);
        }
        return sb.toString();
    }

    /**
     * Resolves a top-level metadata object by its {@code <Type>.<Name>} prefix.
     *
     * <p>Uses the typed {@code Configuration} accessors via {@link MetadataConfigurationCollections}
     * rather than a reflective {@code eGet} walk: the top-level mdclass collections are derived
     * features, so reflection that skips derived references sees nothing for them (that regression
     * made Task/Document/... report {@code exists=false}). Covers every metadata kind, not just the
     * previous ~9.</p>
     */
    private MdObject findTopLevelObject(Configuration config, String type, String name) {
        MetadataKind kind;
        try {
            kind = MetadataKind.fromString(type);
        } catch (MetadataOperationException e) {
            return null;
        }
        for (MdObject candidate : MetadataConfigurationCollections.topLevelForKind(config, kind)) {
            if (candidate != null && name.equalsIgnoreCase(candidate.getName())) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Resolves a nested child object (attribute, tabular section, form, command, template, ...) of
     * the given parent by a {@code <Marker>.<Name>} pair, so FQNs like
     * {@code Document.Задача.Attribute.Описание} return the child requisite rather than the owner.
     */
    private MdObject findChildObject(MdObject parent, String marker, String childName, IBmTransaction tx) {
        String normalizedMarker = normalizeToken(marker);
        if (parent instanceof Subsystem parentSubsystem
                && (normalizedMarker.isEmpty() || isSubsystemMarker(normalizedMarker))) {
            MdObject found = findNonContainmentChild(parent, parentSubsystem.getSubsystems(), childName, tx);
            if (found != null) {
                return found;
            }
        }
        if (parent instanceof ExternalDataSource parentDataSource) {
            if (normalizedMarker.isEmpty() || isTableMarker(normalizedMarker)) {
                MdObject found = findNonContainmentChild(parent, parentDataSource.getTables(), childName, tx);
                if (found != null) {
                    return found;
                }
            }
            if (normalizedMarker.isEmpty() || isCubeMarker(normalizedMarker)) {
                MdObject found = findNonContainmentChild(parent, parentDataSource.getCubes(), childName, tx);
                if (found != null) {
                    return found;
                }
            }
        }
        if (parent instanceof Cube parentCube
                && (normalizedMarker.isEmpty() || isDimensionTableMarker(normalizedMarker))) {
            MdObject found = findNonContainmentChild(parent, parentCube.getDimensionTables(), childName, tx);
            if (found != null) {
                return found;
            }
        }
        for (EReference reference : parent.eClass().getEAllReferences()) {
            if (!reference.isContainment() || !reference.isMany()) {
                continue;
            }
            Object raw = parent.eGet(reference);
            if (!(raw instanceof Collection<?> collection)) {
                continue;
            }
            for (Object element : collection) {
                if (!(element instanceof MdObject child) || childName == null || !childName.equalsIgnoreCase(child.getName())) {
                    continue;
                }
                if (markerMatchesChild(normalizedMarker, reference, child)) {
                    return child;
                }
            }
        }
        return null;
    }

    private MdObject findNonContainmentChild(
            MdObject parent,
            List<? extends MdObject> children,
            String childName,
            IBmTransaction tx
    ) {
        if (children == null || childName == null) {
            return null;
        }
        for (MdObject child : children) {
            if (child == null) {
                continue;
            }
            MdObject resolved = resolveProxyIfNeeded(child, parent, tx);
            if (resolved != null && !resolved.eIsProxy() && childName.equalsIgnoreCase(resolved.getName())) {
                return resolved;
            }
        }
        return null;
    }

    private MdObject resolveProxyIfNeeded(MdObject candidate, EObject context, IBmTransaction tx) {
        if (candidate == null || !candidate.eIsProxy()) {
            return candidate;
        }
        try {
            EObject resolved = EcoreUtil.resolve(candidate, context);
            if (resolved instanceof MdObject md && !md.eIsProxy()) {
                return md;
            }
        } catch (RuntimeException ignored) {
            // Fall through to transaction URI resolution.
        }
        if (tx != null) {
            URI uri = EcoreUtil.getURI(candidate);
            if (uri != null) {
                try {
                    IBmObject byUri = tx.getObjectByUri(uri);
                    if (byUri instanceof MdObject md && !md.eIsProxy()) {
                        return md;
                    }
                } catch (RuntimeException ignored) {
                    // Fall through to toTransactionObject.
                }
            }
            try {
                MdObject mapped = tx.toTransactionObject(candidate);
                if (mapped != null && !mapped.eIsProxy()) {
                    return mapped;
                }
            } catch (RuntimeException ignored) {
                // Keep proxy unresolved.
            }
        }
        return candidate;
    }

    private boolean isSubsystemMarker(String normalizedMarker) {
        return "subsystem".equals(normalizedMarker) //$NON-NLS-1$
                || "subsystems".equals(normalizedMarker) //$NON-NLS-1$
                || "подсистема".equals(normalizedMarker) //$NON-NLS-1$
                || "подсистемы".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean isTableMarker(String normalizedMarker) {
        return "table".equals(normalizedMarker) //$NON-NLS-1$
                || "tables".equals(normalizedMarker) //$NON-NLS-1$
                || "таблица".equals(normalizedMarker) //$NON-NLS-1$
                || "таблицы".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean isCubeMarker(String normalizedMarker) {
        return "cube".equals(normalizedMarker) //$NON-NLS-1$
                || "cubes".equals(normalizedMarker) //$NON-NLS-1$
                || "куб".equals(normalizedMarker) //$NON-NLS-1$
                || "кубы".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean isDimensionTableMarker(String normalizedMarker) {
        return "dimensiontable".equals(normalizedMarker) //$NON-NLS-1$
                || "dimensiontables".equals(normalizedMarker) //$NON-NLS-1$
                || "таблицаизмерения".equals(normalizedMarker) //$NON-NLS-1$
                || "таблицыизмерения".equals(normalizedMarker) //$NON-NLS-1$
                || "таблицаизмерений".equals(normalizedMarker) //$NON-NLS-1$
                || "таблицыизмерений".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean isFunctionMarker(String normalizedMarker) {
        return "function".equals(normalizedMarker) //$NON-NLS-1$
                || "functions".equals(normalizedMarker) //$NON-NLS-1$
                || "функция".equals(normalizedMarker) //$NON-NLS-1$
                || "функции".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean isFieldMarker(String normalizedMarker) {
        return "field".equals(normalizedMarker) //$NON-NLS-1$
                || "fields".equals(normalizedMarker) //$NON-NLS-1$
                || "tablefield".equals(normalizedMarker) //$NON-NLS-1$
                || "tablefields".equals(normalizedMarker) //$NON-NLS-1$
                || "поле".equals(normalizedMarker) //$NON-NLS-1$
                || "поля".equals(normalizedMarker) //$NON-NLS-1$
                || "полетаблицы".equals(normalizedMarker) //$NON-NLS-1$
                || "полятаблицы".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean isDimensionMarker(String normalizedMarker) {
        return "dimension".equals(normalizedMarker) //$NON-NLS-1$
                || "dimensions".equals(normalizedMarker) //$NON-NLS-1$
                || "измерение".equals(normalizedMarker) //$NON-NLS-1$
                || "измерения".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean isResourceMarker(String normalizedMarker) {
        return "resource".equals(normalizedMarker) //$NON-NLS-1$
                || "resources".equals(normalizedMarker) //$NON-NLS-1$
                || "ресурс".equals(normalizedMarker) //$NON-NLS-1$
                || "ресурсы".equals(normalizedMarker); //$NON-NLS-1$
    }

    private boolean markerMatchesChild(String marker, EReference reference, MdObject child) {
        if (marker.isEmpty()) {
            return true;
        }
        String canonicalMarker = normalizeToken(canonicalizeChildMarker(marker));
        String refName = normalizeToken(reference.getName());
        if (marker.equals(refName) || marker.equals(singularizeToken(refName))
                || canonicalMarker.equals(refName) || canonicalMarker.equals(singularizeToken(refName))) {
            return true;
        }
        String className = child.eClass().getName();
        String normalizedClass = normalizeToken(className);
        if (marker.equals(normalizedClass) || canonicalMarker.equals(normalizedClass)) {
            return true;
        }
        for (String suffix : CHILD_CLASS_SUFFIXES) {
            String normalizedSuffix = normalizeToken(suffix);
            if (className.endsWith(suffix)
                    && (marker.equals(normalizedSuffix) || canonicalMarker.equals(normalizedSuffix))) {
                return true;
            }
        }
        return false;
    }

    private String normalizeToken(String value) {
        if (value == null) {
            return ""; //$NON-NLS-1$
        }
        String lowered = value.trim().toLowerCase(Locale.ROOT).replace('ё', 'е');
        StringBuilder sb = new StringBuilder(lowered.length());
        for (int i = 0; i < lowered.length(); i++) {
            char ch = lowered.charAt(i);
            if (ch == '_' || ch == '-' || ch == '.' || Character.isWhitespace(ch)) {
                continue;
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    private String singularizeToken(String value) {
        if (value == null || value.isBlank()) {
            return ""; //$NON-NLS-1$
        }
        if (value.endsWith("ies")) { //$NON-NLS-1$
            return value.substring(0, value.length() - 3) + "y"; //$NON-NLS-1$
        }
        if (value.endsWith("s") && !value.endsWith("ss")) { //$NON-NLS-1$ //$NON-NLS-2$
            return value.substring(0, value.length() - 1);
        }
        return value;
    }

    private Object formatCollectionValue(Collection<?> collection, EObject owner, IBmTransaction tx) {
        if (collection == null || collection.isEmpty()) {
            return List.of();
        }
        List<Object> formatted = new ArrayList<>();
        for (Object entry : collection) {
            formatted.add(formatScalarValue(entry, owner, tx));
        }
        return formatted;
    }

    private Object formatScalarValue(Object value, EObject owner, IBmTransaction tx) {
        if (value == null) {
            return ""; //$NON-NLS-1$
        }
        if (value instanceof EObject eObject) {
            return formatEObjectReference(eObject, owner, tx, Collections.newSetFromMap(new IdentityHashMap<>()));
        }
        return String.valueOf(value);
    }

    private String formatEObjectReference(
            EObject object,
            EObject context,
            IBmTransaction tx,
            Set<EObject> visited
    ) {
        if (object == null) {
            return ""; //$NON-NLS-1$
        }
        EObject target = object;
        if (target instanceof MdObject md && md.eIsProxy()) {
            target = resolveProxyIfNeeded(md, context, tx);
        }
        if (!visited.add(target)) {
            return target.eClass().getName();
        }
        String bmTopFqn = resolveTopFqnIfSelfTop(target);
        if (bmTopFqn != null && !bmTopFqn.isBlank()) {
            return bmTopFqn;
        }
        String hierarchicalFqn = buildHierarchicalFqn(target, context, tx, visited);
        if (hierarchicalFqn != null && !hierarchicalFqn.isBlank()) {
            return hierarchicalFqn;
        }
        if (target.eIsProxy() && target instanceof InternalEObject internal) {
            String proxyFqn = extractProxyFqn(internal.eProxyURI());
            if (proxyFqn != null && !proxyFqn.isBlank()) {
                return proxyFqn;
            }
        }
        String fqn = resolveFqn(target);
        if (fqn != null && !fqn.isBlank()) {
            return fqn;
        }
        String name = extractTrimmedName(target);
        if (!name.isBlank()) {
            return target.eClass().getName() + "." + name; //$NON-NLS-1$
        }
        return target.eClass().getName();
    }

    private String extractProxyFqn(URI proxyUri) {
        if (proxyUri == null) {
            return null;
        }
        try {
            if (BmUriUtil.isBmUri(proxyUri)) {
                String topFqn = BmUriUtil.extractTopObjectFqn(proxyUri);
                if (topFqn != null && !topFqn.isBlank()) {
                    return topFqn;
                }
            }
        } catch (RuntimeException ignored) {
            // Fall through to URI fragment extraction.
        }
        String fragment = proxyUri.fragment();
        if (fragment != null && !fragment.isBlank() && !"/".equals(fragment.trim())) { //$NON-NLS-1$
            return fragment;
        }
        return null;
    }

    private String buildHierarchicalFqn(
            EObject target,
            EObject context,
            IBmTransaction tx,
            Set<EObject> visited
    ) {
        String name = extractTrimmedName(target);
        if (name.isBlank()) {
            return null;
        }
        if (target instanceof Table table && table.getParentDataSource() != null) {
            String parentFqn = formatEObjectReference(table.getParentDataSource(), target, tx, visited);
            if (!parentFqn.isBlank()) {
                return parentFqn + ".Table." + name; //$NON-NLS-1$
            }
        }
        if (target instanceof Cube cube && cube.getParentDataSource() != null) {
            String parentFqn = formatEObjectReference(cube.getParentDataSource(), target, tx, visited);
            if (!parentFqn.isBlank()) {
                return parentFqn + ".Cube." + name; //$NON-NLS-1$
            }
        }
        if (target instanceof DimensionTable dimensionTable && dimensionTable.getParentCube() != null) {
            String parentFqn = formatEObjectReference(dimensionTable.getParentCube(), target, tx, visited);
            if (!parentFqn.isBlank()) {
                return parentFqn + ".DimensionTable." + name; //$NON-NLS-1$
            }
        }
        if (target instanceof Subsystem subsystem && subsystem.getParentSubsystem() != null) {
            String parentFqn = formatEObjectReference(subsystem.getParentSubsystem(), target, tx, visited);
            if (!parentFqn.isBlank()) {
                return parentFqn + ".Subsystem." + name; //$NON-NLS-1$
            }
        }
        EObject container = target.eContainer();
        if (container instanceof MdObject parentMd && !(container instanceof Configuration)) {
            String parentFqn = formatEObjectReference(parentMd, context, tx, visited);
            if (!parentFqn.isBlank()) {
                return parentFqn + "." + extractCanonicalChildSegment(target) + "." + name; //$NON-NLS-1$ //$NON-NLS-2$
            }
        }
        return null;
    }

    private String extractCanonicalChildSegment(EObject object) {
        String className = object.eClass().getName();
        for (String suffix : CHILD_CLASS_SUFFIXES) {
            if (className.endsWith(suffix)) {
                return suffix;
            }
        }
        return className;
    }

    private String extractTrimmedName(EObject object) {
        EStructuralFeature nameFeature = object.eClass().getEStructuralFeature("name"); //$NON-NLS-1$
        if (nameFeature == null) {
            return ""; //$NON-NLS-1$
        }
        Object rawName = object.eGet(nameFeature);
        return rawName == null ? "" : String.valueOf(rawName).trim(); //$NON-NLS-1$
    }

    private String resolveTopFqnIfSelfTop(EObject object) {
        if (!(object instanceof IBmObject bmObject)) {
            return null;
        }
        try {
            if (bmObject.bmIsTransient() || !bmObject.bmIsTop()) {
                return null;
            }
            String fqn = bmObject.bmGetFqn();
            return fqn != null && !fqn.isBlank() ? fqn : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private String resolveFqn(EObject object) {
        if (!(object instanceof IBmObject bmObject)) {
            return null;
        }
        String fqn = BmObjectHelper.safeTopFqn(bmObject);
        return fqn.isBlank() ? null : fqn;
    }

    private boolean isStringMapContainment(EReference reference) {
        if (reference == null || !reference.isContainment() || !reference.isMany()) {
            return false;
        }
        var entryType = reference.getEReferenceType();
        if (entryType == null) {
            return false;
        }
        EStructuralFeature keyFeature = entryType.getEStructuralFeature("key"); //$NON-NLS-1$
        EStructuralFeature valueFeature = entryType.getEStructuralFeature("value"); //$NON-NLS-1$
        if (!(keyFeature instanceof EAttribute keyAttr) || !(valueFeature instanceof EAttribute valueAttr)) {
            return false;
        }
        return isStringDataType(keyAttr.getEAttributeType()) && isStringDataType(valueAttr.getEAttributeType());
    }

    private boolean isStringDataType(EDataType dataType) {
        if (dataType == null) {
            return false;
        }
        Class<?> instanceClass = dataType.getInstanceClass();
        if (instanceClass == String.class) {
            return true;
        }
        String className = dataType.getInstanceClassName();
        return "java.lang.String".equals(className); //$NON-NLS-1$
    }

    private Map<String, String> extractStringMapEntries(Collection<?> collection) {
        Map<String, String> map = new LinkedHashMap<>();
        for (Object item : collection) {
            if (!(item instanceof EObject entry)) {
                continue;
            }
            EStructuralFeature keyFeature = entry.eClass().getEStructuralFeature("key"); //$NON-NLS-1$
            EStructuralFeature valueFeature = entry.eClass().getEStructuralFeature("value"); //$NON-NLS-1$
            if (keyFeature == null || valueFeature == null) {
                continue;
            }
            Object rawKey = entry.eGet(keyFeature);
            Object rawValue = entry.eGet(valueFeature);
            if (rawKey == null || rawValue == null) {
                continue;
            }
            String key = String.valueOf(rawKey).trim();
            String value = String.valueOf(rawValue);
            if (!key.isBlank() && !value.isBlank()) {
                map.put(key, value);
            }
        }
        return map;
    }

    @FunctionalInterface
    private interface ReadOnlyTask<T> {
        T execute();
    }
}

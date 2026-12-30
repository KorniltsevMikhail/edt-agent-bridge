package com.codepilot1c.core.edt.rights;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.util.EcoreUtil;

import com._1c.g5.v8.bm.core.BmUriUtil;
import com._1c.g5.v8.bm.core.IBmNamespace;
import com._1c.g5.v8.bm.core.IBmObject;
import com._1c.g5.v8.bm.core.IBmPlatformTransaction;
import com._1c.g5.v8.dt.mcore.DerivedField;
import com._1c.g5.v8.dt.mcore.Field;
import com._1c.g5.v8.dt.mcore.FieldSource;
import com._1c.g5.v8.dt.mcore.StandardTabularPart;
import com._1c.g5.v8.dt.mcore.StandardTabularPartSource;
import com._1c.g5.v8.dt.metadata.mdclass.AccountingFlag;
import com._1c.g5.v8.dt.metadata.mdclass.AccountingRegister;
import com._1c.g5.v8.dt.metadata.mdclass.AccumulationRegister;
import com._1c.g5.v8.dt.metadata.mdclass.AddressingAttribute;
import com._1c.g5.v8.dt.metadata.mdclass.BasicCommand;
import com._1c.g5.v8.dt.metadata.mdclass.BasicFeature;
import com._1c.g5.v8.dt.metadata.mdclass.BasicTabularSection;
import com._1c.g5.v8.dt.metadata.mdclass.BusinessProcess;
import com._1c.g5.v8.dt.metadata.mdclass.CalculationRegister;
import com._1c.g5.v8.dt.metadata.mdclass.Catalog;
import com._1c.g5.v8.dt.metadata.mdclass.ChartOfAccounts;
import com._1c.g5.v8.dt.metadata.mdclass.ChartOfCalculationTypes;
import com._1c.g5.v8.dt.metadata.mdclass.ChartOfCharacteristicTypes;
import com._1c.g5.v8.dt.metadata.mdclass.Column;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.Cube;
import com._1c.g5.v8.dt.metadata.mdclass.DataProcessor;
import com._1c.g5.v8.dt.metadata.mdclass.DataProcessorTabularSection;
import com._1c.g5.v8.dt.metadata.mdclass.DbObjectTabularSection;
import com._1c.g5.v8.dt.metadata.mdclass.Dimension;
import com._1c.g5.v8.dt.metadata.mdclass.DimensionTable;
import com._1c.g5.v8.dt.metadata.mdclass.Document;
import com._1c.g5.v8.dt.metadata.mdclass.DocumentJournal;
import com._1c.g5.v8.dt.metadata.mdclass.Enum;
import com._1c.g5.v8.dt.metadata.mdclass.ExchangePlan;
import com._1c.g5.v8.dt.metadata.mdclass.ExtDimensionAccountingFlag;
import com._1c.g5.v8.dt.metadata.mdclass.ExternalDataSource;
import com._1c.g5.v8.dt.metadata.mdclass.FilterCriterion;
import com._1c.g5.v8.dt.metadata.mdclass.Function;
import com._1c.g5.v8.dt.metadata.mdclass.HTTPService;
import com._1c.g5.v8.dt.metadata.mdclass.InformationRegister;
import com._1c.g5.v8.dt.metadata.mdclass.IntegrationService;
import com._1c.g5.v8.dt.metadata.mdclass.IntegrationServiceChannel;
import com._1c.g5.v8.dt.metadata.mdclass.MdObject;
import com._1c.g5.v8.dt.metadata.mdclass.Method;
import com._1c.g5.v8.dt.metadata.mdclass.Operation;
import com._1c.g5.v8.dt.metadata.mdclass.Recalculation;
import com._1c.g5.v8.dt.metadata.mdclass.RegisterDimension;
import com._1c.g5.v8.dt.metadata.mdclass.RegisterResource;
import com._1c.g5.v8.dt.metadata.mdclass.Report;
import com._1c.g5.v8.dt.metadata.mdclass.ReportTabularSection;
import com._1c.g5.v8.dt.metadata.mdclass.Resource;
import com._1c.g5.v8.dt.metadata.mdclass.StandardAttribute;
import com._1c.g5.v8.dt.metadata.mdclass.Subsystem;
import com._1c.g5.v8.dt.metadata.mdclass.Table;
import com._1c.g5.v8.dt.metadata.mdclass.Task;
import com._1c.g5.v8.dt.metadata.mdclass.URLTemplate;
import com._1c.g5.v8.dt.metadata.mdclass.WebService;
import com.codepilot1c.core.edt.BmObjectHelper;
import com.codepilot1c.core.edt.metadata.MetadataConfigurationCollections;
import com.codepilot1c.core.edt.metadata.MetadataKind;
import com.codepilot1c.core.edt.metadata.MetadataOperationCode;
import com.codepilot1c.core.edt.metadata.MetadataOperationException;

/**
 * Resolves metadata objects and nested subobjects for 1C role rights operations (both English and
 * Russian FQN forms) and formats canonical FQNs for inspection.
 *
 * <p>In the EDT rights model ({@code ObjectRights.getObject()}):
 * <ul>
 *   <li>Custom subobjects (attributes, tabular sections, tabular section attributes, dimensions,
 *       resources, commands, accounting flags, recalculations, operations, URL templates, methods,
 *       external data source fields/functions, integration service channels) are contained
 *       {@link MdObject} children.</li>
 *   <li>Standard attributes are {@link com._1c.g5.v8.dt.mcore.Field} elements (non-{@link DerivedField})
 *       of a {@link FieldSource} (e.g. {@code Catalog}, {@code Document}, {@code BasicRegister},
 *       {@code DocumentJournal}, {@code BasicTabularSection}, {@code StandardTabularPart}), NOT
 *       {@link com._1c.g5.v8.dt.metadata.mdclass.StandardAttribute}.</li>
 *   <li>Standard tabular sections (e.g. {@code ChartOfAccounts.ExtDimensionTypes}) are
 *       {@link StandardTabularPart} elements of a {@link StandardTabularPartSource}.</li>
 *   <li>Nested {@link Subsystem}, {@link Table}, {@link Cube}, and {@link DimensionTable} objects
 *       are non-containment BM top objects linked from their parent collections.</li>
 * </ul>
 */
final class RoleRightsTargetResolver {

    private static final String CONFIGURATION_FQN = "Configuration"; //$NON-NLS-1$
    private static final String STANDARD_ATTRIBUTE_SEGMENT = "StandardAttribute"; //$NON-NLS-1$
    private static final String STANDARD_TABULAR_SECTION_SEGMENT = "StandardTabularSection"; //$NON-NLS-1$

    /** Maps normalized EN and RU standard attribute names to their canonical EN name. */
    private static final Map<String, String> STANDARD_ATTRIBUTE_EN_BY_ALIAS = buildStandardAttributeAliases();

    /** Maps normalized EN and RU standard tabular section names to their canonical EN name. */
    private static final Map<String, String> STANDARD_TABULAR_SECTION_EN_BY_ALIAS = buildStandardTabularSectionAliases();

    private RoleRightsTargetResolver() {
    }

    /** Resolved target inside the active transaction together with its canonical EN FQN. */
    record ResolvedTarget(EObject target, String canonicalFqn) {
    }

    /**
     * Resolves a top-level or nested metadata object FQN (EN or RU) directly inside the transaction
     * graph rooted at {@code txConfiguration}.
     *
     * <p>Top-level objects and non-containment nested BM top objects ({@link Subsystem},
     * {@link Table}, {@link Cube}, {@link DimensionTable}) are mapped via
     * {@link IBmPlatformTransaction#toTransactionObject(EObject)}; contained children are traversed
     * directly on the transaction-bound parent so we never invoke {@code toTransactionObject} on
     * non-top contained children.</p>
     */
    static ResolvedTarget resolveTarget(Configuration txConfiguration, IBmPlatformTransaction transaction,
            String rawFqn) {
        return resolveTarget(txConfiguration, transaction, null, rawFqn);
    }

    static ResolvedTarget resolveTarget(Configuration txConfiguration, IBmPlatformTransaction transaction,
            IBmNamespace namespace, String rawFqn) {
        if (rawFqn == null || rawFqn.isBlank()) {
            throw new MetadataOperationException(MetadataOperationCode.INVALID_METADATA_NAME,
                    "object_fqn is required", false); //$NON-NLS-1$
        }
        String trimmed = rawFqn.trim();
        String[] segments = trimmed.split("\\.", -1); //$NON-NLS-1$
        for (String segment : segments) {
            if (segment.isBlank()) {
                throw new MetadataOperationException(MetadataOperationCode.INVALID_METADATA_NAME,
                        "Invalid empty segment in object_fqn: " + rawFqn, false); //$NON-NLS-1$
            }
        }

        String firstNormalized = normalizeToken(segments[0]);
        if ("configuration".equals(firstNormalized) || "конфигурация".equals(firstNormalized)) { //$NON-NLS-1$ //$NON-NLS-2$
            if (segments.length == 1) {
                return new ResolvedTarget(txConfiguration, CONFIGURATION_FQN);
            }
            if (segments.length == 2) {
                String configName = txConfiguration.getName();
                if (configName == null || configName.isBlank() || configName.equals(segments[1])) {
                    return new ResolvedTarget(txConfiguration, CONFIGURATION_FQN);
                }
                throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                        "Object not found: " + trimmed, false); //$NON-NLS-1$
            }
            throw new MetadataOperationException(MetadataOperationCode.INVALID_METADATA_NAME,
                    "Configuration does not support nested object_fqn segments: " + rawFqn, false); //$NON-NLS-1$
        }

        if (segments.length < 2 || (segments.length % 2) != 0) {
            throw new MetadataOperationException(MetadataOperationCode.INVALID_METADATA_NAME,
                    "object_fqn must be in Kind.Name[.SubKind.SubName...] form: " + rawFqn, false); //$NON-NLS-1$
        }

        MetadataKind topKind = parseTopKind(segments[0]);
        String topName = segments[1];
        MdObject topObject = findMdObjectByName(
                txConfiguration,
                MetadataConfigurationCollections.topLevelForKind(txConfiguration, topKind),
                topName,
                transaction);
        if (topObject == null) {
            topObject = resolveTopObjectByBmFqn(
                    transaction, namespace, topKind.getFqnPrefix() + "." + topName, MdObject.class); //$NON-NLS-1$
        }
        if (topObject == null) {
            throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                    "Object not found: " + trimmed, false); //$NON-NLS-1$
        }

        EObject current = toTransactionIfTop(transaction, topObject, txConfiguration);
        String resolvedTopName = current instanceof MdObject md && md.getName() != null
                ? md.getName() : topObject.getName();
        StringBuilder canonical = new StringBuilder();
        canonical.append(topKind.getFqnPrefix()).append('.').append(resolvedTopName);

        for (int i = 2; i < segments.length; i += 2) {
            String childKindToken = segments[i];
            String childName = segments[i + 1];
            ChildKind childKind = ChildKind.fromToken(childKindToken);
            if (childKind == null) {
                throw new MetadataOperationException(MetadataOperationCode.INVALID_METADATA_NAME,
                        "Unknown subobject kind '" + childKindToken + "' in object_fqn: " + rawFqn, false); //$NON-NLS-1$ //$NON-NLS-2$
            }
            ResolvedStep step = resolveChildStep(current, transaction, namespace, childKind, childName,
                    canonical.toString(), trimmed);
            current = step.target();
            canonical.append('.').append(step.canonicalKind()).append('.').append(step.canonicalName());
        }

        return new ResolvedTarget(current, canonical.toString());
    }

    /**
     * Formats the canonical English FQN for any {@link EObject} referenced by
     * {@code ObjectRights.getObject()}.
     */
    static String resolveCanonicalFqn(EObject object) {
        if (object == null) {
            return "(unknown)"; //$NON-NLS-1$
        }
        if (object.eIsProxy()) {
            String proxyFqn = formatProxyFqn(object);
            if (proxyFqn != null && !proxyFqn.isBlank()) {
                return proxyFqn;
            }
        }
        if (object instanceof Configuration) {
            return CONFIGURATION_FQN;
        }
        if (object instanceof Field field) {
            if (field instanceof DerivedField derived && derived.getSource() != null) {
                return resolveCanonicalFqn(derived.getSource());
            }
            EObject owner = field.eContainer();
            String fieldName = field.getName();
            if (owner != null && fieldName != null && !fieldName.isBlank()) {
                String ownerFqn = resolveCanonicalFqn(owner);
                if (ownerFqn != null && !ownerFqn.isBlank() && !"(unknown)".equals(ownerFqn)) { //$NON-NLS-1$
                    return ownerFqn + "." + STANDARD_ATTRIBUTE_SEGMENT + "." + fieldName; //$NON-NLS-1$ //$NON-NLS-2$
                }
            }
            return fieldName != null && !fieldName.isBlank()
                    ? STANDARD_ATTRIBUTE_SEGMENT + "." + fieldName //$NON-NLS-1$
                    : object.eClass().getName();
        }
        if (object instanceof StandardTabularPart part) {
            EObject owner = part.eContainer();
            String partName = part.getName();
            if (owner != null && partName != null && !partName.isBlank()) {
                String ownerFqn = resolveCanonicalFqn(owner);
                if (ownerFqn != null && !ownerFqn.isBlank() && !"(unknown)".equals(ownerFqn)) { //$NON-NLS-1$
                    return ownerFqn + "." + STANDARD_TABULAR_SECTION_SEGMENT + "." + partName; //$NON-NLS-1$ //$NON-NLS-2$
                }
            }
            return partName != null && !partName.isBlank()
                    ? STANDARD_TABULAR_SECTION_SEGMENT + "." + partName //$NON-NLS-1$
                    : object.eClass().getName();
        }
        if (object instanceof StandardAttribute stdAttr) {
            EObject owner = stdAttr.eContainer();
            String attrName = stdAttr.getName();
            if (owner != null && attrName != null && !attrName.isBlank()) {
                String ownerFqn = resolveCanonicalFqn(owner);
                if (ownerFqn != null && !ownerFqn.isBlank() && !"(unknown)".equals(ownerFqn)) { //$NON-NLS-1$
                    return ownerFqn + "." + STANDARD_ATTRIBUTE_SEGMENT + "." + attrName; //$NON-NLS-1$ //$NON-NLS-2$
                }
            }
            return attrName != null && !attrName.isBlank()
                    ? STANDARD_ATTRIBUTE_SEGMENT + "." + attrName //$NON-NLS-1$
                    : object.eClass().getName();
        }
        if (object instanceof MdObject mdObject) {
            return resolveMdObjectFqn(mdObject);
        }
        if (object instanceof IBmObject bmObject && !bmObject.bmIsTransient() && bmObject.bmIsTop()) {
            String fqn = BmObjectHelper.safeTopFqn(bmObject);
            if (fqn != null && !fqn.isBlank()) {
                return fqn;
            }
        }
        return object.eClass() != null ? object.eClass().getName() : "(unknown)"; //$NON-NLS-1$
    }

    private static String resolveMdObjectFqn(MdObject mdObject) {
        EObject container = mdObject.eContainer();
        String name = mdObject.getName();
        if (container != null && !(container instanceof Configuration)) {
            String parentFqn = resolveCanonicalFqn(container);
            String childSegment = canonicalChildSegment(mdObject);
            if (parentFqn != null && !parentFqn.isBlank() && !"(unknown)".equals(parentFqn) //$NON-NLS-1$
                    && name != null && !name.isBlank()) {
                return parentFqn + "." + childSegment + "." + name; //$NON-NLS-1$ //$NON-NLS-2$
            }
        }

        // Top-level or non-containment nested BM top object: prefer live BM FQN when attached
        if (mdObject instanceof IBmObject bmObject && !bmObject.bmIsTransient() && bmObject.bmIsTop()) {
            String bmFqn = BmObjectHelper.safeTopFqn(bmObject);
            if (bmFqn != null && !bmFqn.isBlank()) {
                return bmFqn;
            }
        }

        // Non-containment nested BM top objects when detached/transient (Subsystem, Table, Cube, DimensionTable)
        if (mdObject instanceof Subsystem subsystem && subsystem.getParentSubsystem() != null) {
            String parentFqn = resolveCanonicalFqn(subsystem.getParentSubsystem());
            if (name != null && !name.isBlank()) {
                return parentFqn + ".Subsystem." + name; //$NON-NLS-1$
            }
        }
        if (mdObject instanceof Table table && table.getParentDataSource() != null) {
            String parentFqn = resolveCanonicalFqn(table.getParentDataSource());
            if (name != null && !name.isBlank()) {
                return parentFqn + ".Table." + name; //$NON-NLS-1$
            }
        }
        if (mdObject instanceof Cube cube && cube.getParentDataSource() != null) {
            String parentFqn = resolveCanonicalFqn(cube.getParentDataSource());
            if (name != null && !name.isBlank()) {
                return parentFqn + ".Cube." + name; //$NON-NLS-1$
            }
        }
        if (mdObject instanceof DimensionTable dimensionTable && dimensionTable.getParentCube() != null) {
            String parentFqn = resolveCanonicalFqn(dimensionTable.getParentCube());
            if (name != null && !name.isBlank()) {
                return parentFqn + ".DimensionTable." + name; //$NON-NLS-1$
            }
        }

        if (mdObject.eClass() != null && name != null && !name.isBlank()) {
            return mdObject.eClass().getName() + "." + name; //$NON-NLS-1$
        }
        return mdObject.eClass() != null ? mdObject.eClass().getName() : "(unknown)"; //$NON-NLS-1$
    }

    private static String canonicalChildSegment(MdObject child) {
        if (child instanceof AccountingFlag) {
            return ChildKind.ACCOUNTING_FLAG.canonicalSegment;
        }
        if (child instanceof ExtDimensionAccountingFlag) {
            return ChildKind.EXT_DIMENSION_ACCOUNTING_FLAG.canonicalSegment;
        }
        if (child instanceof AddressingAttribute) {
            return ChildKind.ADDRESSING_ATTRIBUTE.canonicalSegment;
        }
        if (child instanceof RegisterDimension || child instanceof Dimension) {
            return ChildKind.DIMENSION.canonicalSegment;
        }
        if (child instanceof RegisterResource || child instanceof Resource) {
            return ChildKind.RESOURCE.canonicalSegment;
        }
        if (child instanceof BasicFeature) {
            return ChildKind.ATTRIBUTE.canonicalSegment;
        }
        if (child instanceof BasicTabularSection) {
            return ChildKind.TABULAR_SECTION.canonicalSegment;
        }
        if (child instanceof BasicCommand) {
            return ChildKind.COMMAND.canonicalSegment;
        }
        if (child instanceof Recalculation) {
            return ChildKind.RECALCULATION.canonicalSegment;
        }
        if (child instanceof Operation) {
            return ChildKind.OPERATION.canonicalSegment;
        }
        if (child instanceof URLTemplate) {
            return ChildKind.URL_TEMPLATE.canonicalSegment;
        }
        if (child instanceof Method) {
            return ChildKind.METHOD.canonicalSegment;
        }
        if (child instanceof com._1c.g5.v8.dt.metadata.mdclass.Field) {
            return ChildKind.FIELD.canonicalSegment;
        }
        if (child instanceof Function) {
            return ChildKind.FUNCTION.canonicalSegment;
        }
        if (child instanceof IntegrationServiceChannel) {
            return ChildKind.INTEGRATION_SERVICE_CHANNEL.canonicalSegment;
        }
        if (child instanceof Column) {
            return ChildKind.COLUMN.canonicalSegment;
        }
        if (child instanceof Subsystem) {
            return ChildKind.SUBSYSTEM.canonicalSegment;
        }
        if (child instanceof Table) {
            return ChildKind.TABLE.canonicalSegment;
        }
        if (child instanceof Cube) {
            return ChildKind.CUBE.canonicalSegment;
        }
        if (child instanceof DimensionTable) {
            return ChildKind.DIMENSION_TABLE.canonicalSegment;
        }
        return child.eClass() != null ? child.eClass().getName() : "Subobject"; //$NON-NLS-1$
    }

    private record ResolvedStep(EObject target, String canonicalKind, String canonicalName) {
    }

    private static ResolvedStep resolveChildStep(EObject parent, IBmPlatformTransaction transaction,
            IBmNamespace namespace, ChildKind childKind, String childName, String parentFqn, String fullFqn) {
        if (childKind == ChildKind.STANDARD_ATTRIBUTE) {
            if (!(parent instanceof FieldSource fieldSource)) {
                throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                        "Object " + parentFqn + " does not have StandardAttribute children (for " + fullFqn + ")", //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                        false);
            }
            Field field = findStandardField(fieldSource, childName);
            if (field == null) {
                throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                        "StandardAttribute '" + childName + "' not found on " + parentFqn //$NON-NLS-1$ //$NON-NLS-2$
                                + " (object_fqn: " + fullFqn + ")", false); //$NON-NLS-1$ //$NON-NLS-2$
            }
            return new ResolvedStep(field, STANDARD_ATTRIBUTE_SEGMENT, field.getName());
        }

        if (childKind == ChildKind.STANDARD_TABULAR_SECTION) {
            if (!(parent instanceof StandardTabularPartSource partSource)) {
                throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                        "Object " + parentFqn + " does not have StandardTabularSection children (for " //$NON-NLS-1$ //$NON-NLS-2$
                                + fullFqn + ")", false); //$NON-NLS-1$
            }
            StandardTabularPart part = findStandardTabularPart(partSource, childName);
            if (part == null) {
                throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                        "StandardTabularSection '" + childName + "' not found on " + parentFqn //$NON-NLS-1$ //$NON-NLS-2$
                                + " (object_fqn: " + fullFqn + ")", false); //$NON-NLS-1$ //$NON-NLS-2$
            }
            return new ResolvedStep(part, STANDARD_TABULAR_SECTION_SEGMENT, part.getName());
        }

        List<? extends MdObject> children = childrenForKind(parent, childKind);
        if (children == null) {
            throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                    "Object " + parentFqn + " does not support " + childKind.canonicalSegment //$NON-NLS-1$ //$NON-NLS-2$
                            + " children (object_fqn: " + fullFqn + ")", false); //$NON-NLS-1$ //$NON-NLS-2$
        }
        MdObject child = findMdObjectByName(parent, children, childName, transaction);
        if (child == null && isNestedBmTopChildKind(childKind)) {
            String nestedFqn = parentFqn + "." + childKind.canonicalSegment + "." + childName; //$NON-NLS-1$ //$NON-NLS-2$
            child = resolveTopObjectByBmFqn(transaction, namespace, nestedFqn, expectedNestedBmTopClass(childKind));
        }
        if (child == null) {
            throw new MetadataOperationException(MetadataOperationCode.METADATA_NOT_FOUND,
                    childKind.canonicalSegment + " '" + childName + "' not found on " + parentFqn //$NON-NLS-1$ //$NON-NLS-2$
                            + " (object_fqn: " + fullFqn + ")", false); //$NON-NLS-1$ //$NON-NLS-2$
        }
        EObject txChild = toTransactionIfTop(transaction, child, parent);
        String resolvedName = txChild instanceof MdObject md && md.getName() != null ? md.getName() : child.getName();
        return new ResolvedStep(txChild, childKind.canonicalSegment, resolvedName);
    }

    private static boolean isNestedBmTopChildKind(ChildKind kind) {
        return kind == ChildKind.SUBSYSTEM
                || kind == ChildKind.TABLE
                || kind == ChildKind.CUBE
                || kind == ChildKind.DIMENSION_TABLE;
    }

    private static Class<? extends MdObject> expectedNestedBmTopClass(ChildKind kind) {
        return switch (kind) {
            case SUBSYSTEM -> Subsystem.class;
            case TABLE -> Table.class;
            case CUBE -> Cube.class;
            case DIMENSION_TABLE -> DimensionTable.class;
            default -> MdObject.class;
        };
    }

    private static List<? extends MdObject> childrenForKind(EObject parent, ChildKind childKind) {
        return switch (childKind) {
            case ATTRIBUTE -> attributesOf(parent);
            case TABULAR_SECTION -> tabularSectionsOf(parent);
            case DIMENSION -> dimensionsOf(parent);
            case RESOURCE -> resourcesOf(parent);
            case COMMAND -> commandsOf(parent);
            case ACCOUNTING_FLAG -> parent instanceof ChartOfAccounts coa ? coa.getAccountingFlags() : null;
            case EXT_DIMENSION_ACCOUNTING_FLAG ->
                    parent instanceof ChartOfAccounts coa ? coa.getExtDimensionAccountingFlags() : null;
            case ADDRESSING_ATTRIBUTE -> parent instanceof Task task ? task.getAddressingAttributes() : null;
            case RECALCULATION -> parent instanceof CalculationRegister cr ? cr.getRecalculations() : null;
            case OPERATION -> parent instanceof WebService ws ? ws.getOperations() : null;
            case URL_TEMPLATE -> parent instanceof HTTPService hs ? hs.getUrlTemplates() : null;
            case METHOD -> parent instanceof URLTemplate ut ? ut.getMethods() : null;
            case FIELD -> fieldsOf(parent);
            case SUBSYSTEM -> parent instanceof Subsystem sub ? sub.getSubsystems() : null;
            case TABLE -> parent instanceof ExternalDataSource eds ? eds.getTables() : null;
            case CUBE -> parent instanceof ExternalDataSource eds ? eds.getCubes() : null;
            case DIMENSION_TABLE -> parent instanceof Cube cube ? cube.getDimensionTables() : null;
            case FUNCTION -> parent instanceof ExternalDataSource eds ? eds.getFunctions() : null;
            case INTEGRATION_SERVICE_CHANNEL ->
                    parent instanceof IntegrationService is ? is.getIntegrationServiceChannels() : null;
            case COLUMN -> parent instanceof DocumentJournal dj ? dj.getColumns() : null;
            case STANDARD_ATTRIBUTE, STANDARD_TABULAR_SECTION -> null;
        };
    }

    private static List<? extends MdObject> attributesOf(EObject parent) {
        if (parent instanceof Catalog o) {
            return o.getAttributes();
        }
        if (parent instanceof Document o) {
            return o.getAttributes();
        }
        if (parent instanceof ExchangePlan o) {
            return o.getAttributes();
        }
        if (parent instanceof ChartOfAccounts o) {
            return o.getAttributes();
        }
        if (parent instanceof ChartOfCharacteristicTypes o) {
            return o.getAttributes();
        }
        if (parent instanceof ChartOfCalculationTypes o) {
            return o.getAttributes();
        }
        if (parent instanceof BusinessProcess o) {
            return o.getAttributes();
        }
        if (parent instanceof Task o) {
            return o.getAttributes();
        }
        if (parent instanceof Report o) {
            return o.getAttributes();
        }
        if (parent instanceof DataProcessor o) {
            return o.getAttributes();
        }
        if (parent instanceof InformationRegister o) {
            return o.getAttributes();
        }
        if (parent instanceof AccumulationRegister o) {
            return o.getAttributes();
        }
        if (parent instanceof AccountingRegister o) {
            return o.getAttributes();
        }
        if (parent instanceof CalculationRegister o) {
            return o.getAttributes();
        }
        if (parent instanceof DbObjectTabularSection o) {
            return o.getAttributes();
        }
        if (parent instanceof ReportTabularSection o) {
            return o.getAttributes();
        }
        if (parent instanceof DataProcessorTabularSection o) {
            return o.getAttributes();
        }
        return null;
    }

    private static List<? extends MdObject> tabularSectionsOf(EObject parent) {
        if (parent instanceof Catalog o) {
            return o.getTabularSections();
        }
        if (parent instanceof Document o) {
            return o.getTabularSections();
        }
        if (parent instanceof ExchangePlan o) {
            return o.getTabularSections();
        }
        if (parent instanceof ChartOfAccounts o) {
            return o.getTabularSections();
        }
        if (parent instanceof ChartOfCharacteristicTypes o) {
            return o.getTabularSections();
        }
        if (parent instanceof ChartOfCalculationTypes o) {
            return o.getTabularSections();
        }
        if (parent instanceof BusinessProcess o) {
            return o.getTabularSections();
        }
        if (parent instanceof Task o) {
            return o.getTabularSections();
        }
        if (parent instanceof Report o) {
            return o.getTabularSections();
        }
        if (parent instanceof DataProcessor o) {
            return o.getTabularSections();
        }
        return null;
    }

    private static List<? extends MdObject> dimensionsOf(EObject parent) {
        if (parent instanceof InformationRegister o) {
            return o.getDimensions();
        }
        if (parent instanceof AccumulationRegister o) {
            return o.getDimensions();
        }
        if (parent instanceof AccountingRegister o) {
            return o.getDimensions();
        }
        if (parent instanceof CalculationRegister o) {
            return o.getDimensions();
        }
        if (parent instanceof Cube o) {
            return o.getDimensions();
        }
        return null;
    }

    private static List<? extends MdObject> resourcesOf(EObject parent) {
        if (parent instanceof InformationRegister o) {
            return o.getResources();
        }
        if (parent instanceof AccumulationRegister o) {
            return o.getResources();
        }
        if (parent instanceof AccountingRegister o) {
            return o.getResources();
        }
        if (parent instanceof CalculationRegister o) {
            return o.getResources();
        }
        if (parent instanceof Cube o) {
            return o.getResources();
        }
        return null;
    }

    private static List<? extends MdObject> commandsOf(EObject parent) {
        if (parent instanceof Catalog o) {
            return o.getCommands();
        }
        if (parent instanceof Document o) {
            return o.getCommands();
        }
        if (parent instanceof ExchangePlan o) {
            return o.getCommands();
        }
        if (parent instanceof ChartOfAccounts o) {
            return o.getCommands();
        }
        if (parent instanceof ChartOfCharacteristicTypes o) {
            return o.getCommands();
        }
        if (parent instanceof ChartOfCalculationTypes o) {
            return o.getCommands();
        }
        if (parent instanceof BusinessProcess o) {
            return o.getCommands();
        }
        if (parent instanceof Task o) {
            return o.getCommands();
        }
        if (parent instanceof Report o) {
            return o.getCommands();
        }
        if (parent instanceof DataProcessor o) {
            return o.getCommands();
        }
        if (parent instanceof InformationRegister o) {
            return o.getCommands();
        }
        if (parent instanceof AccumulationRegister o) {
            return o.getCommands();
        }
        if (parent instanceof AccountingRegister o) {
            return o.getCommands();
        }
        if (parent instanceof CalculationRegister o) {
            return o.getCommands();
        }
        if (parent instanceof DocumentJournal o) {
            return o.getCommands();
        }
        if (parent instanceof Enum o) {
            return o.getCommands();
        }
        if (parent instanceof FilterCriterion o) {
            return o.getCommands();
        }
        if (parent instanceof Table o) {
            return o.getCommands();
        }
        if (parent instanceof Cube o) {
            return o.getCommands();
        }
        if (parent instanceof DimensionTable o) {
            return o.getCommands();
        }
        return null;
    }

    private static List<? extends MdObject> fieldsOf(EObject parent) {
        if (parent instanceof Table table) {
            return table.getTableFields();
        }
        if (parent instanceof DimensionTable dimensionTable) {
            return dimensionTable.getFields();
        }
        return null;
    }

    private static Field findStandardField(FieldSource fieldSource, String requestedName) {
        String normalizedRequest = normalizeToken(requestedName);
        String canonicalAlias = STANDARD_ATTRIBUTE_EN_BY_ALIAS.get(normalizedRequest);
        Field caseInsensitiveMatch = null;

        for (Field field : fieldSource.getFields()) {
            if (field == null || field instanceof DerivedField) {
                continue;
            }
            String enName = field.getName();
            String ruName = field.getNameRu();
            if (requestedName.equals(enName) || requestedName.equals(ruName)) {
                return field;
            }
            if (caseInsensitiveMatch == null) {
                if (enName != null && enName.equalsIgnoreCase(requestedName)) {
                    caseInsensitiveMatch = field;
                } else if (ruName != null && normalizeToken(ruName).equals(normalizedRequest)) {
                    caseInsensitiveMatch = field;
                } else if (canonicalAlias != null && enName != null && enName.equalsIgnoreCase(canonicalAlias)) {
                    caseInsensitiveMatch = field;
                }
            }
        }
        return caseInsensitiveMatch;
    }

    private static StandardTabularPart findStandardTabularPart(StandardTabularPartSource source,
            String requestedName) {
        String normalizedRequest = normalizeToken(requestedName);
        String canonicalAlias = STANDARD_TABULAR_SECTION_EN_BY_ALIAS.get(normalizedRequest);
        StandardTabularPart caseInsensitiveMatch = null;

        for (StandardTabularPart part : source.getTabularParts()) {
            if (part == null) {
                continue;
            }
            String enName = part.getName();
            String ruName = part.getNameRu();
            if (requestedName.equals(enName) || requestedName.equals(ruName)) {
                return part;
            }
            if (caseInsensitiveMatch == null) {
                if (enName != null && enName.equalsIgnoreCase(requestedName)) {
                    caseInsensitiveMatch = part;
                } else if (ruName != null && normalizeToken(ruName).equals(normalizedRequest)) {
                    caseInsensitiveMatch = part;
                } else if (canonicalAlias != null && enName != null && enName.equalsIgnoreCase(canonicalAlias)) {
                    caseInsensitiveMatch = part;
                }
            }
        }
        return caseInsensitiveMatch;
    }

    private static MdObject findMdObjectByName(EObject context, List<? extends MdObject> objects, String name,
            IBmPlatformTransaction transaction) {
        if (objects == null || name == null) {
            return null;
        }
        MdObject caseInsensitiveMatch = null;
        for (MdObject candidate : objects) {
            if (candidate == null) {
                continue;
            }
            EObject resolved = candidate.eIsProxy() ? resolveProxy(context, candidate, transaction) : candidate;
            if (!(resolved instanceof MdObject md) || md.eIsProxy()) {
                continue;
            }
            String candidateName = md.getName();
            if (name.equals(candidateName)) {
                return md;
            }
            if (caseInsensitiveMatch == null && candidateName != null && candidateName.equalsIgnoreCase(name)) {
                caseInsensitiveMatch = md;
            }
        }
        return caseInsensitiveMatch;
    }

    private static EObject resolveProxy(EObject context, EObject proxy, IBmPlatformTransaction transaction) {
        if (proxy == null || !proxy.eIsProxy()) {
            return proxy;
        }
        if (context != null) {
            try {
                EObject resolved = EcoreUtil.resolve(proxy, context);
                if (resolved != null && !resolved.eIsProxy()) {
                    return resolved;
                }
            } catch (RuntimeException ignored) {
                // Fall through to BM transaction lookup
            }
        }
        URI proxyUri = extractProxyUri(proxy);
        if (transaction != null && proxyUri != null) {
            try {
                IBmObject byUri = transaction.getObjectByUri(proxyUri);
                if (byUri != null && !byUri.eIsProxy()) {
                    return byUri;
                }
            } catch (RuntimeException ignored) {
                // Fall through to toTransactionObject
            }
        }
        if (transaction != null) {
            try {
                EObject txObj = transaction.toTransactionObject(proxy);
                if (txObj != null && !txObj.eIsProxy()) {
                    return txObj;
                }
            } catch (RuntimeException ignored) {
                // Leave proxy unresolved
            }
        }
        return proxy;
    }

    private static <T extends MdObject> T resolveTopObjectByBmFqn(IBmPlatformTransaction transaction,
            IBmNamespace namespace, String fqn, Class<T> expectedClass) {
        if (transaction == null || namespace == null || fqn == null || fqn.isBlank()) {
            return null;
        }
        try {
            IBmObject exact = transaction.getTopObjectByFqn(namespace, fqn);
            if (exact != null && !exact.eIsProxy() && expectedClass.isInstance(exact)) {
                return expectedClass.cast(exact);
            }
        } catch (RuntimeException ignored) {
            // Fall through to case-insensitive lookup
        }
        try {
            Iterator<IBmObject> matches = transaction.getTopObjectsByFqnIgnoreCase(namespace, fqn);
            if (matches != null) {
                while (matches.hasNext()) {
                    IBmObject candidate = matches.next();
                    if (candidate != null && !candidate.eIsProxy() && expectedClass.isInstance(candidate)) {
                        return expectedClass.cast(candidate);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Not resolvable via BM index
        }
        return null;
    }

    private static MetadataKind parseTopKind(String kindToken) {
        try {
            return MetadataKind.fromString(kindToken);
        } catch (MetadataOperationException e) {
            throw new MetadataOperationException(MetadataOperationCode.INVALID_METADATA_NAME,
                    "Unknown metadata kind in FQN: " + kindToken, false, e); //$NON-NLS-1$
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends EObject> T toTransactionIfTop(IBmPlatformTransaction transaction, T object,
            EObject context) {
        if (object == null) {
            return null;
        }
        EObject resolved = object.eIsProxy() ? resolveProxy(context, object, transaction) : object;
        if (transaction == null || resolved.eContainer() != null) {
            return (T) resolved;
        }
        try {
            EObject txObject = transaction.toTransactionObject(resolved);
            if (txObject != null && !txObject.eIsProxy()) {
                return (T) txObject;
            }
        } catch (RuntimeException ignored) {
            // Fall through to URI lookup
        }
        URI uri = extractProxyUri(resolved);
        if (uri != null) {
            try {
                IBmObject byUri = transaction.getObjectByUri(uri);
                if (byUri != null && !byUri.eIsProxy()) {
                    return (T) byUri;
                }
            } catch (RuntimeException ignored) {
                // Fall back to resolved object
            }
        }
        return (T) resolved;
    }

    private static URI extractProxyUri(EObject object) {
        if (object == null) {
            return null;
        }
        if (object instanceof InternalEObject internal && internal.eProxyURI() != null) {
            return internal.eProxyURI();
        }
        try {
            return EcoreUtil.getURI(object);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String formatProxyFqn(EObject proxy) {
        URI uri = extractProxyUri(proxy);
        if (uri == null) {
            return null;
        }
        if (BmUriUtil.isBmUri(uri)) {
            String topFqn = BmUriUtil.extractTopObjectFqn(uri);
            if (topFqn == null || topFqn.isBlank()) {
                return null;
            }
            String containmentPath = BmUriUtil.extractContainmentPath(uri);
            if (containmentPath == null || containmentPath.isBlank() || "/".equals(containmentPath)) { //$NON-NLS-1$
                return topFqn;
            }
            String formattedPath = formatBmContainmentPath(containmentPath);
            if (formattedPath != null && !formattedPath.isBlank()) {
                return topFqn + "." + formattedPath; //$NON-NLS-1$
            }
            return topFqn + "#" + containmentPath; //$NON-NLS-1$
        }
        String fragment = uri.fragment();
        if (fragment != null && !fragment.isBlank() && !"/".equals(fragment) && !"-1".equals(fragment)) { //$NON-NLS-1$ //$NON-NLS-2$
            return fragment.startsWith("/") ? fragment.substring(1) : fragment; //$NON-NLS-1$
        }
        String lastSegment = uri.lastSegment();
        if (lastSegment != null && !lastSegment.isBlank()) {
            return lastSegment;
        }
        return uri.toString();
    }

    private static String formatBmContainmentPath(String containmentPath) {
        String trimmed = containmentPath.startsWith("/") ? containmentPath.substring(1) : containmentPath; //$NON-NLS-1$
        if (trimmed.isBlank()) {
            return null;
        }
        String[] parts = trimmed.split("/"); //$NON-NLS-1$
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            int colon = part.indexOf(':');
            if (colon <= 0 || colon == part.length() - 1) {
                return null;
            }
            String feature = part.substring(0, colon);
            String encodedId = part.substring(colon + 1);
            String decodedId;
            try {
                decodedId = BmUriUtil.decodeCollectionItemId(encodedId);
            } catch (RuntimeException e) {
                decodedId = encodedId;
            }
            String segmentKind;
            String segmentName = decodedId;
            if ("fields".equals(feature) && decodedId.startsWith("StandardAttribute:")) { //$NON-NLS-1$ //$NON-NLS-2$
                segmentKind = STANDARD_ATTRIBUTE_SEGMENT;
                segmentName = decodedId.substring("StandardAttribute:".length()); //$NON-NLS-1$
            } else {
                segmentKind = mapBmFeatureToSegmentKind(feature);
                if (segmentKind == null) {
                    return null;
                }
            }
            if (segmentName.isBlank()) {
                return null;
            }
            if (sb.length() > 0) {
                sb.append('.');
            }
            sb.append(segmentKind).append('.').append(segmentName);
        }
        return sb.toString();
    }

    private static String mapBmFeatureToSegmentKind(String feature) {
        return switch (feature) {
            case "attributes" -> ChildKind.ATTRIBUTE.canonicalSegment; //$NON-NLS-1$
            case "tabularSections" -> ChildKind.TABULAR_SECTION.canonicalSegment; //$NON-NLS-1$
            case "tabularParts" -> ChildKind.STANDARD_TABULAR_SECTION.canonicalSegment; //$NON-NLS-1$
            case "dimensions" -> ChildKind.DIMENSION.canonicalSegment; //$NON-NLS-1$
            case "resources" -> ChildKind.RESOURCE.canonicalSegment; //$NON-NLS-1$
            case "commands" -> ChildKind.COMMAND.canonicalSegment; //$NON-NLS-1$
            case "accountingFlags" -> ChildKind.ACCOUNTING_FLAG.canonicalSegment; //$NON-NLS-1$
            case "extDimensionAccountingFlags" -> ChildKind.EXT_DIMENSION_ACCOUNTING_FLAG.canonicalSegment; //$NON-NLS-1$
            case "addressingAttributes" -> ChildKind.ADDRESSING_ATTRIBUTE.canonicalSegment; //$NON-NLS-1$
            case "recalculations" -> ChildKind.RECALCULATION.canonicalSegment; //$NON-NLS-1$
            case "operations" -> ChildKind.OPERATION.canonicalSegment; //$NON-NLS-1$
            case "urlTemplates" -> ChildKind.URL_TEMPLATE.canonicalSegment; //$NON-NLS-1$
            case "methods" -> ChildKind.METHOD.canonicalSegment; //$NON-NLS-1$
            case "tableFields", "fields" -> ChildKind.FIELD.canonicalSegment; //$NON-NLS-1$ //$NON-NLS-2$
            case "functions" -> ChildKind.FUNCTION.canonicalSegment; //$NON-NLS-1$
            case "integrationServiceChannels" -> ChildKind.INTEGRATION_SERVICE_CHANNEL.canonicalSegment; //$NON-NLS-1$
            case "columns" -> ChildKind.COLUMN.canonicalSegment; //$NON-NLS-1$
            default -> null;
        };
    }

    private static String normalizeToken(String value) {
        if (value == null) {
            return ""; //$NON-NLS-1$
        }
        String lowered = value.trim().toLowerCase(Locale.ROOT).replace('ё', 'е');
        StringBuilder sb = new StringBuilder(lowered.length());
        for (int i = 0; i < lowered.length(); i++) {
            char ch = lowered.charAt(i);
            if (ch == '_' || ch == '-' || Character.isWhitespace(ch)) {
                continue;
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    private static Map<String, String> buildStandardAttributeAliases() {
        Map<String, String> map = new HashMap<>();
        registerAlias(map, "Ref", "Ссылка"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "DeletionMark", "ПометкаУдаления"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Code", "Код"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Description", "Наименование"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Parent", "Родитель"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Owner", "Владелец"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "IsFolder", "ЭтоГруппа"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Predefined", "Предопределенный"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "PredefinedDataName", "ИмяПредопределенныхДанных"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Number", "Номер"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Date", "Дата"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Posted", "Проведен"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "LineNumber", "НомерСтроки"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Period", "Период"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Recorder", "Регистратор"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Active", "Активность"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "RecordType", "ВидДвижения"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Account", "Счет"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "AccountDr", "СчетДт"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "AccountCr", "СчетКт"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ExtDimensionDr", "СубконтоДт"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ExtDimensionCr", "СубконтоКт"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Type", "Вид"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Order", "Порядок"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "OffBalance", "Забалансовый"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ValueType", "ТипЗначения"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ActionPeriodIsBasic", "ПериодДействияБазовый"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "CalculationType", "ВидРасчета"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "RegistrationPeriod", "ПериодРегистрации"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "BegOfActionPeriod", "НачалоПериодаДействия"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "EndOfActionPeriod", "КонецПериодаДействия"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "BegOfBasePeriod", "НачалоБазовогоПериода"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "EndOfBasePeriod", "КонецБазовогоПериода"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ReversingEntry", "Сторно"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Started", "Стартован"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Completed", "Завершен"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "HeadTask", "ГлавнаяЗадача"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "BusinessProcess", "БизнесПроцесс"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "RoutePoint", "ТочкаМаршрута"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Executed", "Выполнена"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "SentNo", "НомерОтправленного"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ReceivedNo", "НомерПринятого"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ThisNode", "ЭтотУзел"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "ExtDimensionType", "ВидСубконто"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "TurnoversOnly", "ТолькоОбороты"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "Predefined", "Предопределённый"); //$NON-NLS-1$ //$NON-NLS-2$
        return Map.copyOf(map);
    }

    private static Map<String, String> buildStandardTabularSectionAliases() {
        Map<String, String> map = new HashMap<>();
        registerAlias(map, "ExtDimensionTypes", "ВидыСубконто"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "BaseCalculationTypes", "БазовыеВидыРасчета"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "DisplacingCalculationTypes", "ВытесняющиеВидыРасчета"); //$NON-NLS-1$ //$NON-NLS-2$
        registerAlias(map, "LeadingCalculationTypes", "ВедущиеВидыРасчета"); //$NON-NLS-1$ //$NON-NLS-2$
        return Map.copyOf(map);
    }

    private static void registerAlias(Map<String, String> map, String canonicalEn, String ruAlias) {
        map.put(normalizeToken(canonicalEn), canonicalEn);
        map.put(normalizeToken(ruAlias), canonicalEn);
    }

    enum ChildKind {
        ATTRIBUTE("Attribute"), //$NON-NLS-1$
        STANDARD_ATTRIBUTE(STANDARD_ATTRIBUTE_SEGMENT),
        TABULAR_SECTION("TabularSection"), //$NON-NLS-1$
        STANDARD_TABULAR_SECTION(STANDARD_TABULAR_SECTION_SEGMENT),
        DIMENSION("Dimension"), //$NON-NLS-1$
        RESOURCE("Resource"), //$NON-NLS-1$
        COMMAND("Command"), //$NON-NLS-1$
        ACCOUNTING_FLAG("AccountingFlag"), //$NON-NLS-1$
        EXT_DIMENSION_ACCOUNTING_FLAG("ExtDimensionAccountingFlag"), //$NON-NLS-1$
        ADDRESSING_ATTRIBUTE("AddressingAttribute"), //$NON-NLS-1$
        RECALCULATION("Recalculation"), //$NON-NLS-1$
        OPERATION("Operation"), //$NON-NLS-1$
        URL_TEMPLATE("URLTemplate"), //$NON-NLS-1$
        METHOD("Method"), //$NON-NLS-1$
        FIELD("Field"), //$NON-NLS-1$
        SUBSYSTEM("Subsystem"), //$NON-NLS-1$
        TABLE("Table"), //$NON-NLS-1$
        CUBE("Cube"), //$NON-NLS-1$
        DIMENSION_TABLE("DimensionTable"), //$NON-NLS-1$
        FUNCTION("Function"), //$NON-NLS-1$
        INTEGRATION_SERVICE_CHANNEL("IntegrationServiceChannel"), //$NON-NLS-1$
        COLUMN("Column"); //$NON-NLS-1$

        final String canonicalSegment;

        ChildKind(String canonicalSegment) {
            this.canonicalSegment = canonicalSegment;
        }

        static ChildKind fromToken(String token) {
            return switch (normalizeToken(token)) {
                case "attribute", "attributes", "реквизит", "реквизиты" -> ATTRIBUTE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "standardattribute", "standardattributes", "стандартныйреквизит", "стандартныереквизиты" -> STANDARD_ATTRIBUTE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "tabularsection", "tabularsections", "табличнаячасть", "табличныечасти" -> TABULAR_SECTION; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "standardtabularsection", "standardtabularsections", "стандартнаятабличнаячасть", "стандартныетабличныечасти" -> STANDARD_TABULAR_SECTION; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "dimension", "dimensions", "измерение", "измерения" -> DIMENSION; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "resource", "resources", "ресурс", "ресурсы" -> RESOURCE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "command", "commands", "команда", "команды" -> COMMAND; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "accountingflag", "accountingflags", "признакучета", "признакиучета" -> ACCOUNTING_FLAG; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "extdimensionaccountingflag", "extdimensionaccountingflags", "признакучетасубконто", "признакиучетасубконто" -> EXT_DIMENSION_ACCOUNTING_FLAG; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "addressingattribute", "addressingattributes", "реквизитадресации", "реквизитыадресации" -> ADDRESSING_ATTRIBUTE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "recalculation", "recalculations", "перерасчет", "перерасчеты" -> RECALCULATION; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "operation", "operations", "операция", "операции" -> OPERATION; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "urltemplate", "urltemplates", "шаблонurl", "шаблоныurl" -> URL_TEMPLATE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "method", "methods", "метод", "методы" -> METHOD; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "field", "fields", "поле", "поля" -> FIELD; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "subsystem", "subsystems", "подсистема", "подсистемы" -> SUBSYSTEM; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "table", "tables", "таблица", "таблицы" -> TABLE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "cube", "cubes", "куб", "кубы" -> CUBE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "dimensiontable", "dimensiontables", "таблицаизмерения", "таблицыизмерений", "таблицаизмерений" -> DIMENSION_TABLE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
                case "function", "functions", "функция", "функции" -> FUNCTION; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                case "integrationservicechannel", "integrationservicechannels", "channel", "каналсервисаинтеграции", "каналысервисаинтеграции", "канал" -> INTEGRATION_SERVICE_CHANNEL; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                case "column", "columns", "графа", "графы" -> COLUMN; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                default -> null;
            };
        }
    }
}

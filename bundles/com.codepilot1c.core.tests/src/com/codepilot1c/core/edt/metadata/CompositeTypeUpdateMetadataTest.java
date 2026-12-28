package com.codepilot1c.core.edt.metadata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.eclipse.core.resources.IProject;
import org.junit.Test;

import com._1c.g5.v8.bm.core.IBmObject;
import com._1c.g5.v8.bm.core.IBmPlatformTransaction;
import com._1c.g5.v8.bm.core.IBmTransaction;
import com._1c.g5.v8.bm.integration.IBmPlatformGlobalEditingContext;
import com._1c.g5.v8.bm.integration.IBmPlatformTask;
import com._1c.g5.v8.bm.integration.IBmSingleNamespaceTask;
import com._1c.g5.v8.derived.IDerivedDataManager;
import com._1c.g5.v8.dt.core.platform.IBmModelManager;
import com._1c.g5.v8.dt.core.platform.IConfigurationProvider;
import com._1c.g5.v8.dt.core.platform.IDerivedDataManagerProvider;
import com._1c.g5.v8.dt.core.platform.IDtProject;
import com._1c.g5.v8.dt.core.platform.IDtProjectManager;
import com._1c.g5.v8.dt.core.platform.IV8Project;
import com._1c.g5.v8.dt.core.platform.IV8ProjectManager;
import com._1c.g5.v8.dt.mcore.DateFractions;
import com._1c.g5.v8.dt.mcore.McoreFactory;
import com._1c.g5.v8.dt.mcore.StringQualifiers;
import com._1c.g5.v8.dt.mcore.Type;
import com._1c.g5.v8.dt.mcore.TypeDescription;
import com._1c.g5.v8.dt.mcore.TypeItem;
import com._1c.g5.v8.dt.metadata.mdclass.Catalog;
import com._1c.g5.v8.dt.metadata.mdclass.CatalogAttribute;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.Constant;
import com._1c.g5.v8.dt.metadata.mdclass.DefinedType;
import com._1c.g5.v8.dt.metadata.mdclass.MdClassFactory;
import com._1c.g5.v8.dt.platform.version.Version;
import com.codepilot1c.core.edt.validation.MetadataRequestValidationService;

/**
 * Verifies composite {@link TypeDescription} updates in {@code update_metadata},
 * {@code add_metadata_child}, and {@link MetadataRequestValidationService}.
 */
public class CompositeTypeUpdateMetadataTest {

    private static final String PROJECT_NAME = "TestCfg"; //$NON-NLS-1$
    private static final String CATALOG_FQN = "Catalog.СессииСканирования"; //$NON-NLS-1$
    private static final String ATTRIBUTE_FQN = CATALOG_FQN + ".Attribute.Результат"; //$NON-NLS-1$
    private static final String CONSTANT_FQN = "Constant.НастройкаРезультата"; //$NON-NLS-1$
    private static final String DEFINED_TYPE_FQN = "DefinedType.СоставнойРезультат"; //$NON-NLS-1$

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler);
    }

    private static final class Fixture {
        final Configuration configuration;
        final Catalog catalog;
        final CatalogAttribute attribute;
        final Constant constant;
        final DefinedType definedType;
        final Type catalogRefA;
        final Type catalogRefB;
        final Type documentRefC;
        final Type stringType;
        final Type numberType;
        final Type dateType;
        final List<IBmObject> availableTypes;
        final EdtMetadataService service;

        Fixture() {
            configuration = MdClassFactory.eINSTANCE.createConfiguration();
            configuration.setName("Конфигурация"); //$NON-NLS-1$
            configuration.setUuid(UUID.randomUUID());

            catalogRefA = createType("CatalogRef.Контрагенты", "СправочникСсылка.Контрагенты"); //$NON-NLS-1$ //$NON-NLS-2$
            catalogRefB = createType("CatalogRef.Номенклатура", "СправочникСсылка.Номенклатура"); //$NON-NLS-1$ //$NON-NLS-2$
            documentRefC = createType("DocumentRef.ПриемкаТоваров", "ДокументСсылка.ПриемкаТоваров"); //$NON-NLS-1$ //$NON-NLS-2$
            stringType = createType("String", "Строка"); //$NON-NLS-1$ //$NON-NLS-2$
            numberType = createType("Number", "Число"); //$NON-NLS-1$ //$NON-NLS-2$
            dateType = createType("Date", "Дата"); //$NON-NLS-1$ //$NON-NLS-2$

            availableTypes = new ArrayList<>();
            for (Type type : List.of(catalogRefA, catalogRefB, documentRefC, stringType, numberType, dateType)) {
                if (type instanceof IBmObject bmObject) {
                    availableTypes.add(bmObject);
                }
            }

            catalog = MdClassFactory.eINSTANCE.createCatalog();
            catalog.setName("СессииСканирования"); //$NON-NLS-1$
            catalog.setUuid(UUID.randomUUID());

            attribute = MdClassFactory.eINSTANCE.createCatalogAttribute();
            attribute.setName("Результат"); //$NON-NLS-1$
            attribute.setUuid(UUID.randomUUID());
            TypeDescription initialType = McoreFactory.eINSTANCE.createTypeDescription();
            initialType.getTypes().add(catalogRefA);
            initialType.getTypes().add(stringType);
            StringQualifiers initialSq = McoreFactory.eINSTANCE.createStringQualifiers();
            initialSq.setLength(250);
            initialSq.setFixed(false);
            initialType.setStringQualifiers(initialSq);
            attribute.setType(initialType);
            catalog.getAttributes().add(attribute);
            configuration.getCatalogs().add(catalog);

            constant = MdClassFactory.eINSTANCE.createConstant();
            constant.setName("НастройкаРезультата"); //$NON-NLS-1$
            constant.setUuid(UUID.randomUUID());
            TypeDescription constType = McoreFactory.eINSTANCE.createTypeDescription();
            constType.getTypes().add(catalogRefA);
            constant.setType(constType);
            configuration.getConstants().add(constant);

            definedType = MdClassFactory.eINSTANCE.createDefinedType();
            definedType.setName("СоставнойРезультат"); //$NON-NLS-1$
            definedType.setUuid(UUID.randomUUID());
            TypeDescription dtType = McoreFactory.eINSTANCE.createTypeDescription();
            dtType.getTypes().add(catalogRefA);
            definedType.setType(dtType);
            configuration.getDefinedTypes().add(definedType);

            IProject project = proxy(IProject.class, (p, m, a) -> switch (m.getName()) {
                case "getName" -> PROJECT_NAME; //$NON-NLS-1$
                case "exists", "isOpen", "isAccessible" -> Boolean.TRUE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                default -> null;
            });

            IDtProject dtProject = proxy(IDtProject.class, (p, m, a) -> switch (m.getName()) {
                case "getName" -> PROJECT_NAME; //$NON-NLS-1$
                case "getWorkspaceProject" -> project; //$NON-NLS-1$
                default -> null;
            });

            IDerivedDataManager ddManager = proxy(IDerivedDataManager.class, (p, m, a) -> switch (m.getName()) {
                case "isIdle", "isAllComputed", "waitComputation", //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                        "waitImportantDataComputations", "waitAllComputations" -> Boolean.TRUE; //$NON-NLS-1$ //$NON-NLS-2$
                default -> null;
            });

            IBmPlatformTransaction writeTx = proxy(IBmPlatformTransaction.class, (p, m, a) -> switch (m.getName()) {
                case "toTransactionObject" -> a[0]; //$NON-NLS-1$
                case "getTopObjectIterator" -> availableTypes.iterator(); //$NON-NLS-1$
                case "getContainedObjectIterator" -> List.<IBmObject>of().iterator(); //$NON-NLS-1$
                default -> null;
            });

            IBmTransaction readTx = proxy(IBmTransaction.class, (p, m, a) -> switch (m.getName()) {
                case "toTransactionObject" -> a[0]; //$NON-NLS-1$
                case "getTopObjectIterator" -> availableTypes.iterator(); //$NON-NLS-1$
                case "getContainedObjectIterator" -> List.<IBmObject>of().iterator(); //$NON-NLS-1$
                default -> null;
            });

            IBmPlatformGlobalEditingContext editingContext = proxy(IBmPlatformGlobalEditingContext.class,
                    (p, m, a) -> {
                        if ("execute".equals(m.getName())) { //$NON-NLS-1$
                            for (Object arg : a) {
                                if (arg instanceof IBmPlatformTask<?> task) {
                                    return task.execute(writeTx);
                                }
                            }
                        }
                        return null;
                    });

            IBmModelManager bmModelManager = proxy(IBmModelManager.class, (p, m, a) -> switch (m.getName()) {
                case "getGlobalEditingContext" -> editingContext; //$NON-NLS-1$
                case "forceExport" -> Boolean.TRUE; //$NON-NLS-1$
                case "executeReadOnlyTask" -> { //$NON-NLS-1$
                    for (Object arg : a) {
                        if (arg instanceof IBmSingleNamespaceTask<?> task) {
                            yield task.execute(readTx);
                        }
                        if (arg instanceof IBmPlatformTask<?> task) {
                            yield task.execute(writeTx);
                        }
                    }
                    yield null;
                }
                default -> null;
            });

            IConfigurationProvider configProvider = proxy(IConfigurationProvider.class, (p, m, a) -> {
                if ("getConfiguration".equals(m.getName())) { //$NON-NLS-1$
                    return configuration;
                }
                return null;
            });

            IDtProjectManager dtProjectManager = proxy(IDtProjectManager.class, (p, m, a) -> {
                if ("getDtProject".equals(m.getName())) { //$NON-NLS-1$
                    return dtProject;
                }
                return null;
            });

            IDerivedDataManagerProvider ddProvider = proxy(IDerivedDataManagerProvider.class, (p, m, a) -> {
                if ("get".equals(m.getName())) { //$NON-NLS-1$
                    return ddManager;
                }
                return null;
            });

            IV8Project v8Project = proxy(IV8Project.class, (p, m, a) -> {
                if ("getVersion".equals(m.getName())) { //$NON-NLS-1$
                    return Version.LATEST;
                }
                return null;
            });

            IV8ProjectManager v8ProjectManager = proxy(IV8ProjectManager.class, (p, m, a) -> {
                if ("getProject".equals(m.getName())) { //$NON-NLS-1$
                    return v8Project;
                }
                return null;
            });

            EdtMetadataGateway gateway = new EdtMetadataGateway() {
                @Override
                public IProject resolveProject(String projectName) {
                    return PROJECT_NAME.equals(projectName) ? project : null;
                }

                @Override
                public IConfigurationProvider getConfigurationProvider() {
                    return configProvider;
                }

                @Override
                public IBmModelManager getBmModelManager() {
                    return bmModelManager;
                }

                @Override
                public IDtProjectManager getDtProjectManager() {
                    return dtProjectManager;
                }

                @Override
                public IDerivedDataManagerProvider getDerivedDataManagerProvider() {
                    return ddProvider;
                }

                @Override
                public IV8ProjectManager getV8ProjectManager() {
                    return v8ProjectManager;
                }
            };

            service = new EdtMetadataService(gateway);
        }

        private static Type createType(String name, String nameRu) {
            Type type = McoreFactory.eINSTANCE.createType();
            type.setName(name);
            type.setNameRu(nameRu);
            return type;
        }
    }

    private static List<String> typeNames(TypeDescription description) {
        assertNotNull(description);
        List<String> names = new ArrayList<>();
        for (TypeItem item : description.getTypes()) {
            names.add(item.getName());
        }
        return names;
    }

    @Test
    public void updateMetadataExpandsCatalogAttributeCompositeTypeFromList() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", Map.of("type", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        "CatalogRef.Контрагенты", //$NON-NLS-1$
                        "CatalogRef.Номенклатура", //$NON-NLS-1$
                        "DocumentRef.ПриемкаТоваров"))))); //$NON-NLS-1$

        assertEquals(
                List.of("CatalogRef.Контрагенты", "CatalogRef.Номенклатура", "DocumentRef.ПриемкаТоваров"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                typeNames(fixture.attribute.getType()));
        assertNull(fixture.attribute.getType().getStringQualifiers());
        assertNull(fixture.attribute.getType().getNumberQualifiers());
        assertNull(fixture.attribute.getType().getDateQualifiers());
    }

    @Test
    public void updateMetadataSupportsTypesMapWithMultipleQualifiers() {
        Fixture fixture = new Fixture();

        Map<String, Object> typeMap = new LinkedHashMap<>();
        typeMap.put("types", List.of("CatalogRef.Контрагенты", "String", "Number", "Date")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
        typeMap.put("stringQualifiers", Map.of("length", 180, "fixed", true)); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        typeMap.put("numberQualifiers", Map.of("precision", 12, "fractionDigits", 3, "nonNegative", true)); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
        typeMap.put("dateQualifiers", Map.of("dateFractions", "DATE")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", Map.of("type", typeMap)))); //$NON-NLS-1$ //$NON-NLS-2$

        TypeDescription updated = fixture.attribute.getType();
        assertEquals(
                List.of("CatalogRef.Контрагенты", "String", "Number", "Date"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                typeNames(updated));
        assertNotNull(updated.getStringQualifiers());
        assertEquals(180, updated.getStringQualifiers().getLength());
        assertTrue(updated.getStringQualifiers().isFixed());
        assertNotNull(updated.getNumberQualifiers());
        assertEquals(12, updated.getNumberQualifiers().getPrecision());
        assertEquals(3, updated.getNumberQualifiers().getScale());
        assertTrue(updated.getNumberQualifiers().isNonNegative());
        assertNotNull(updated.getDateQualifiers());
        assertEquals(DateFractions.DATE, updated.getDateQualifiers().getDateFractions());
    }

    @Test
    public void updateMetadataSupportsPipeSeparatedCompositeTypeWithInlineQualifiers() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", Map.of("type", //$NON-NLS-1$ //$NON-NLS-2$
                        "CatalogRef.Контрагенты | DocumentRef.ПриемкаТоваров | String(120) | Number(10, 2)")))); //$NON-NLS-1$

        TypeDescription updated = fixture.attribute.getType();
        assertEquals(
                List.of("CatalogRef.Контрагенты", "DocumentRef.ПриемкаТоваров", "String", "Number"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                typeNames(updated));
        assertNotNull(updated.getStringQualifiers());
        assertEquals(120, updated.getStringQualifiers().getLength());
        assertNotNull(updated.getNumberQualifiers());
        assertEquals(10, updated.getNumberQualifiers().getPrecision());
        assertEquals(2, updated.getNumberQualifiers().getScale());
    }

    @Test
    public void updateMetadataPreservesExistingQualifiersWhenExpandingCompositeType() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", Map.of("type", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        "CatalogRef.Контрагенты", //$NON-NLS-1$
                        "String", //$NON-NLS-1$
                        "DocumentRef.ПриемкаТоваров"))))); //$NON-NLS-1$

        TypeDescription updated = fixture.attribute.getType();
        assertEquals(
                List.of("CatalogRef.Контрагенты", "String", "DocumentRef.ПриемкаТоваров"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                typeNames(updated));
        assertNotNull(updated.getStringQualifiers());
        assertEquals(250, updated.getStringQualifiers().getLength());
        assertFalse(updated.getStringQualifiers().isFixed());
    }

    @Test
    public void updateMetadataSupportsListTypeCombinedWithTopLevelQualifierShorthand() {
        Fixture fixture = new Fixture();

        Map<String, Object> set = new LinkedHashMap<>();
        set.put("type", List.of("CatalogRef.Контрагенты", "String")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        set.put("length", 85); //$NON-NLS-1$

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", set))); //$NON-NLS-1$

        TypeDescription updated = fixture.attribute.getType();
        assertEquals(List.of("CatalogRef.Контрагенты", "String"), typeNames(updated)); //$NON-NLS-1$ //$NON-NLS-2$
        assertNotNull(updated.getStringQualifiers());
        assertEquals(85, updated.getStringQualifiers().getLength());
    }

    @Test
    public void updateMetadataSupportsDottedTypeTypesKeys() {
        Fixture fixture = new Fixture();

        Map<String, Object> set = new LinkedHashMap<>();
        set.put("type.types[0]", "CatalogRef.Контрагенты"); //$NON-NLS-1$ //$NON-NLS-2$
        set.put("type.types[1]", "CatalogRef.Номенклатура"); //$NON-NLS-1$ //$NON-NLS-2$
        set.put("type.types[2]", "DocumentRef.ПриемкаТоваров"); //$NON-NLS-1$ //$NON-NLS-2$

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", set))); //$NON-NLS-1$

        assertEquals(
                List.of("CatalogRef.Контрагенты", "CatalogRef.Номенклатура", "DocumentRef.ПриемкаТоваров"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                typeNames(fixture.attribute.getType()));
    }

    @Test
    public void updateMetadataSupportsCompositeTypeViaChildrenOps() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                CATALOG_FQN,
                Map.of("children_ops", List.of(Map.of( //$NON-NLS-1$
                        "op", "set", //$NON-NLS-1$ //$NON-NLS-2$
                        "child_fqn", ATTRIBUTE_FQN, //$NON-NLS-1$
                        "set", Map.of("type", Map.of( //$NON-NLS-1$ //$NON-NLS-2$
                                "types", List.of( //$NON-NLS-1$
                                        "CatalogRef.Контрагенты", //$NON-NLS-1$
                                        "CatalogRef.Номенклатура", //$NON-NLS-1$
                                        "DocumentRef.ПриемкаТоваров")))))))); //$NON-NLS-1$

        assertEquals(
                List.of("CatalogRef.Контрагенты", "CatalogRef.Номенклатура", "DocumentRef.ПриемкаТоваров"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                typeNames(fixture.attribute.getType()));
    }

    @Test
    public void updateMetadataSupportsCompositeTypeViaAutoRedirectAttributeKey() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                CATALOG_FQN,
                Map.of("set", Map.of( //$NON-NLS-1$
                        "Результат", Map.of( //$NON-NLS-1$
                                "type", List.of( //$NON-NLS-1$
                                        "CatalogRef.Контрагенты", //$NON-NLS-1$
                                        "DocumentRef.ПриемкаТоваров", //$NON-NLS-1$
                                        "String(60)")))))); //$NON-NLS-1$

        TypeDescription updated = fixture.attribute.getType();
        assertEquals(
                List.of("CatalogRef.Контрагенты", "DocumentRef.ПриемкаТоваров", "String"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                typeNames(updated));
        assertNotNull(updated.getStringQualifiers());
        assertEquals(60, updated.getStringQualifiers().getLength());
    }

    @Test
    public void addMetadataChildSupportsCompositeTypeOnCatalogAttribute() throws Exception {
        Fixture fixture = new Fixture();

        Map<String, Object> properties = Map.of("type", List.of( //$NON-NLS-1$
                "CatalogRef.Контрагенты", //$NON-NLS-1$
                "DocumentRef.ПриемкаТоваров", //$NON-NLS-1$
                "String(50)")); //$NON-NLS-1$
        AddMetadataChildRequest request = new AddMetadataChildRequest(
                PROJECT_NAME,
                CATALOG_FQN,
                MetadataChildKind.ATTRIBUTE,
                "ДопРезультат", //$NON-NLS-1$
                null,
                null,
                properties);

        java.lang.reflect.Method collectMethod = EdtMetadataService.class.getDeclaredMethod(
                "collectChildTypeStrings", AddMetadataChildRequest.class); //$NON-NLS-1$
        collectMethod.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Set<String> collected = (java.util.Set<String>) collectMethod.invoke(fixture.service, request);
        assertTrue(collected.contains("CatalogRef.Контрагенты")); //$NON-NLS-1$
        assertTrue(collected.contains("DocumentRef.ПриемкаТоваров")); //$NON-NLS-1$
        assertTrue(collected.contains("String")); //$NON-NLS-1$

        CatalogAttribute created = MdClassFactory.eINSTANCE.createCatalogAttribute();
        created.setName("ДопРезультат"); //$NON-NLS-1$
        created.setUuid(UUID.randomUUID());
        fixture.catalog.getAttributes().add(created);

        Map<String, TypeItem> preResolved = new LinkedHashMap<>();
        preResolved.put("CatalogRef.Контрагенты", fixture.catalogRefA); //$NON-NLS-1$
        preResolved.put("DocumentRef.ПриемкаТоваров", fixture.documentRefC); //$NON-NLS-1$
        preResolved.put("String", fixture.stringType); //$NON-NLS-1$

        IBmPlatformTransaction writeTx = proxy(IBmPlatformTransaction.class, (p, m, a) -> switch (m.getName()) {
            case "toTransactionObject" -> a[0]; //$NON-NLS-1$
            default -> null;
        });

        java.lang.reflect.Method applyMethod = EdtMetadataService.class.getDeclaredMethod(
                "applyDefaultTypeIfNeeded", //$NON-NLS-1$
                Configuration.class,
                com._1c.g5.v8.dt.metadata.mdclass.MdObject.class,
                MetadataChildKind.class,
                Map.class,
                Map.class,
                IBmPlatformTransaction.class,
                String.class,
                String.class);
        applyMethod.setAccessible(true);
        applyMethod.invoke(
                fixture.service,
                fixture.configuration,
                created,
                MetadataChildKind.ATTRIBUTE,
                properties,
                preResolved,
                writeTx,
                CATALOG_FQN,
                "ДопРезультат"); //$NON-NLS-1$

        assertEquals(
                List.of("CatalogRef.Контрагенты", "DocumentRef.ПриемкаТоваров", "String"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                typeNames(created.getType()));
        assertNotNull(created.getType().getStringQualifiers());
        assertEquals(50, created.getType().getStringQualifiers().getLength());
    }

    @Test
    public void updateMetadataDeduplicatesCompositeTypesPreservingOrder() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", Map.of("type", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        "CatalogRef.Контрагенты", //$NON-NLS-1$
                        "CatalogRef.Контрагенты", //$NON-NLS-1$
                        "DocumentRef.ПриемкаТоваров"))))); //$NON-NLS-1$

        assertEquals(
                List.of("CatalogRef.Контрагенты", "DocumentRef.ПриемкаТоваров"), //$NON-NLS-1$ //$NON-NLS-2$
                typeNames(fixture.attribute.getType()));
    }

    @Test
    public void updateMetadataSupportsCompositeTypeOnConstant() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                CONSTANT_FQN,
                Map.of("set", Map.of("type", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        "CatalogRef.Контрагенты", //$NON-NLS-1$
                        "String(75)", //$NON-NLS-1$
                        "Number(10, 2)"))))); //$NON-NLS-1$

        TypeDescription updated = fixture.constant.getType();
        assertEquals(List.of("CatalogRef.Контрагенты", "String", "Number"), typeNames(updated)); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertNotNull(updated.getStringQualifiers());
        assertEquals(75, updated.getStringQualifiers().getLength());
        assertNotNull(updated.getNumberQualifiers());
        assertEquals(10, updated.getNumberQualifiers().getPrecision());
        assertEquals(2, updated.getNumberQualifiers().getScale());
    }

    @Test
    public void updateMetadataSupportsCompositeTypeAndQualifiersOnDefinedType() {
        Fixture fixture = new Fixture();

        fixture.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                DEFINED_TYPE_FQN,
                Map.of("set", Map.of("type", Map.of( //$NON-NLS-1$ //$NON-NLS-2$
                        "types", List.of("CatalogRef.Контрагенты", "String", "Number"), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                        "stringQualifiers", Map.of("length", 90), //$NON-NLS-1$ //$NON-NLS-2$
                        "numberQualifiers", Map.of("precision", 14, "scale", 4)))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

        TypeDescription updated = fixture.definedType.getType();
        assertEquals(List.of("CatalogRef.Контрагенты", "String", "Number"), typeNames(updated)); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertNotNull(updated.getStringQualifiers());
        assertEquals(90, updated.getStringQualifiers().getLength());
        assertNotNull(updated.getNumberQualifiers());
        assertEquals(14, updated.getNumberQualifiers().getPrecision());
        assertEquals(4, updated.getNumberQualifiers().getScale());
    }

    @Test
    public void validationAcceptsCompositeTypeFormatsAndRejectsInvalidComponents() {
        MetadataRequestValidationService validationService = new MetadataRequestValidationService();

        Map<String, Object> listPayload = validationService.normalizeUpdatePayload(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", Map.of("type", List.of("CatalogRef.Контрагенты", "DocumentRef.ПриемкаТоваров", "AnyRef")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
        assertNotNull(listPayload.get("changes")); //$NON-NLS-1$

        Map<String, Object> pipePayload = validationService.normalizeUpdatePayload(
                PROJECT_NAME,
                ATTRIBUTE_FQN,
                Map.of("set", Map.of("type", "String(50)|Number(10,2)|CatalogRef.Контрагенты"))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertNotNull(pipePayload.get("changes")); //$NON-NLS-1$

        MetadataOperationException badPipe = assertThrows(MetadataOperationException.class, () ->
                validationService.normalizeUpdatePayload(
                        PROJECT_NAME,
                        ATTRIBUTE_FQN,
                        Map.of("set", Map.of("type", "CatalogRef.Контрагенты|NotAType")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(badPipe.getMessage().contains("Invalid TypeDescription")); //$NON-NLS-1$

        MetadataOperationException badChildOp = assertThrows(MetadataOperationException.class, () ->
                validationService.normalizeUpdatePayload(
                        PROJECT_NAME,
                        CATALOG_FQN,
                        Map.of("children_ops", List.of(Map.of( //$NON-NLS-1$
                                "op", "set", //$NON-NLS-1$ //$NON-NLS-2$
                                "child_fqn", ATTRIBUTE_FQN, //$NON-NLS-1$
                                "set", Map.of("type", List.of("CatalogRef.Контрагенты", "NotAType"))))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
        assertTrue(badChildOp.getMessage().contains("Invalid TypeDescription")); //$NON-NLS-1$
    }
}

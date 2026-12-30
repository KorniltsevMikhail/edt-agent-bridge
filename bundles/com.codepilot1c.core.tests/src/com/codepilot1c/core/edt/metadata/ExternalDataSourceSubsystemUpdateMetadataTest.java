package com.codepilot1c.core.edt.metadata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.eclipse.core.resources.IProject;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.InternalEObject;
import org.junit.Test;

import com._1c.g5.v8.bm.core.BmUriUtil;
import com._1c.g5.v8.bm.core.IBmNamespace;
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
import com._1c.g5.v8.dt.metadata.mdclass.CommonModule;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.Cube;
import com._1c.g5.v8.dt.metadata.mdclass.DimensionTable;
import com._1c.g5.v8.dt.metadata.mdclass.Enum;
import com._1c.g5.v8.dt.metadata.mdclass.ExternalDataSource;
import com._1c.g5.v8.dt.metadata.mdclass.Field;
import com._1c.g5.v8.dt.metadata.mdclass.Function;
import com._1c.g5.v8.dt.metadata.mdclass.InformationRegister;
import com._1c.g5.v8.dt.metadata.mdclass.MdClassFactory;
import com._1c.g5.v8.dt.metadata.mdclass.MdObject;
import com._1c.g5.v8.dt.metadata.mdclass.Subsystem;
import com._1c.g5.v8.dt.metadata.mdclass.Table;
import com._1c.g5.v8.dt.platform.version.Version;
import com.codepilot1c.core.edt.ast.EdtMetadataInspectorService;
import com.codepilot1c.core.edt.ast.EdtServiceGateway;
import com.codepilot1c.core.edt.ast.MetadataDetailsRequest;
import com.codepilot1c.core.edt.ast.MetadataDetailsResult;
import com.codepilot1c.core.edt.ast.MetadataNode;
import com.codepilot1c.core.edt.ast.ProjectReadinessChecker;
import com.codepilot1c.core.edt.extension.EdtExtensionService;

/**
 * Verifies {@link Subsystem#getContent()} updates and metadata resolution/inspection when
 * {@link ExternalDataSource} non-containment children ({@link Table}, {@link Cube},
 * {@link DimensionTable}) and containment children ({@link Function}, {@link Field}) are present,
 * including EMF proxy / BM-transaction fallback and round-trip inspection.
 */
public class ExternalDataSourceSubsystemUpdateMetadataTest {

    private static final String PROJECT_NAME = "UsoTestCfg"; //$NON-NLS-1$
    private static final String SUBSYSTEM_NAME = "смк_СлужебноеSminex"; //$NON-NLS-1$
    private static final String CHILD_SUBSYSTEM_NAME = "смк_ИнтеграцияСУУ"; //$NON-NLS-1$
    private static final String EDS_NAME = "смк_ДляЗагрузкиИзProject"; //$NON-NLS-1$
    private static final String SUBSYSTEM_FQN = "Subsystem." + SUBSYSTEM_NAME; //$NON-NLS-1$
    private static final String CHILD_SUBSYSTEM_FQN = SUBSYSTEM_FQN + ".Subsystem." + CHILD_SUBSYSTEM_NAME; //$NON-NLS-1$
    private static final String EDS_FQN = "ExternalDataSource." + EDS_NAME; //$NON-NLS-1$

    private static final List<String> USO_TABLE_NAMES = List.of(
            "dbo_vPredecessors", //$NON-NLS-1$
            "dbo_vVolume_timephased", //$NON-NLS-1$
            "dbo_vHumanResource", //$NON-NLS-1$
            "dbo_vMSprojectTasks", //$NON-NLS-1$
            "dbo_vBaselineData", //$NON-NLS-1$
            "dbo_vMSprojects"); //$NON-NLS-1$

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler);
    }

    private static final class Fixture {
        final Configuration configuration;
        final Subsystem subsystem;
        final Subsystem childSubsystem;
        final ExternalDataSource externalDataSource;
        final Map<String, Table> tables = new HashMap<>();
        final Field predecessorField;
        final Cube cube;
        final DimensionTable dimensionTable;
        final Field dimensionTableField;
        final Function function;
        final Enum tsdStatesEnum;
        final InformationRegister tsdStatesRegister;
        final CommonModule tsdExchangeModule;
        final Map<String, IBmObject> bmTopObjectsByFqn = new HashMap<>();
        final Map<URI, IBmObject> bmObjectsByUri = new HashMap<>();
        final List<List<String>> exportedTargetBatches = new ArrayList<>();
        final IBmNamespace bmNamespace;
        final IProject project;
        final IDtProject dtProject;
        final EdtMetadataService service;
        final EdtMetadataInspectorService inspectorService;
        final EdtExtensionService extensionService;

        Fixture() {
            configuration = MdClassFactory.eINSTANCE.createConfiguration();
            configuration.setName("УСО"); //$NON-NLS-1$
            configuration.setUuid(UUID.randomUUID());

            subsystem = MdClassFactory.eINSTANCE.createSubsystem();
            subsystem.setName(SUBSYSTEM_NAME);
            subsystem.setUuid(UUID.randomUUID());
            configuration.getSubsystems().add(subsystem);

            childSubsystem = MdClassFactory.eINSTANCE.createSubsystem();
            childSubsystem.setName(CHILD_SUBSYSTEM_NAME);
            childSubsystem.setUuid(UUID.randomUUID());
            childSubsystem.setParentSubsystem(subsystem);
            subsystem.getSubsystems().add(childSubsystem);

            externalDataSource = MdClassFactory.eINSTANCE.createExternalDataSource();
            externalDataSource.setName(EDS_NAME);
            externalDataSource.setUuid(UUID.randomUUID());
            configuration.getExternalDataSources().add(externalDataSource);

            for (String tableName : USO_TABLE_NAMES) {
                Table table = MdClassFactory.eINSTANCE.createTable();
                table.setName(tableName);
                table.setUuid(UUID.randomUUID());
                table.setParentDataSource(externalDataSource);
                externalDataSource.getTables().add(table);
                tables.put(tableName, table);
            }

            predecessorField = MdClassFactory.eINSTANCE.createField();
            predecessorField.setName("ИдентификаторПроекта"); //$NON-NLS-1$
            predecessorField.setUuid(UUID.randomUUID());
            tables.get("dbo_vPredecessors").getTableFields().add(predecessorField); //$NON-NLS-1$

            cube = MdClassFactory.eINSTANCE.createCube();
            cube.setName("АналитикаПроектов"); //$NON-NLS-1$
            cube.setUuid(UUID.randomUUID());
            cube.setParentDataSource(externalDataSource);
            externalDataSource.getCubes().add(cube);

            dimensionTable = MdClassFactory.eINSTANCE.createDimensionTable();
            dimensionTable.setName("ПроектыИзмерение"); //$NON-NLS-1$
            dimensionTable.setUuid(UUID.randomUUID());
            dimensionTable.setParentCube(cube);
            cube.getDimensionTables().add(dimensionTable);

            dimensionTableField = MdClassFactory.eINSTANCE.createField();
            dimensionTableField.setName("КодПроекта"); //$NON-NLS-1$
            dimensionTableField.setUuid(UUID.randomUUID());
            dimensionTable.getFields().add(dimensionTableField);

            function = MdClassFactory.eINSTANCE.createFunction();
            function.setName("ПолучитьВерсию"); //$NON-NLS-1$
            function.setUuid(UUID.randomUUID());
            externalDataSource.getFunctions().add(function);

            tsdStatesEnum = MdClassFactory.eINSTANCE.createEnum();
            tsdStatesEnum.setName("смк_СостоянияЗаданийТСД"); //$NON-NLS-1$
            tsdStatesEnum.setUuid(UUID.randomUUID());
            configuration.getEnums().add(tsdStatesEnum);

            tsdStatesRegister = MdClassFactory.eINSTANCE.createInformationRegister();
            tsdStatesRegister.setName("смк_СостоянияЗаданийТСД"); //$NON-NLS-1$
            tsdStatesRegister.setUuid(UUID.randomUUID());
            configuration.getInformationRegisters().add(tsdStatesRegister);

            tsdExchangeModule = MdClassFactory.eINSTANCE.createCommonModule();
            tsdExchangeModule.setName("смк_ОбменЗаданиямиТСД"); //$NON-NLS-1$
            tsdExchangeModule.setUuid(UUID.randomUUID());
            configuration.getCommonModules().add(tsdExchangeModule);

            bmNamespace = proxy(IBmNamespace.class, (p, m, a) -> null);

            project = proxy(IProject.class, (p, m, a) -> switch (m.getName()) {
                case "getName" -> PROJECT_NAME; //$NON-NLS-1$
                case "exists", "isOpen", "isAccessible" -> Boolean.TRUE; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                default -> null;
            });

            dtProject = proxy(IDtProject.class, (p, m, a) -> switch (m.getName()) {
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
                case "getTopObjectByFqn" -> bmTopObjectsByFqn.get(String.valueOf(a[1])); //$NON-NLS-1$
                case "getTopObjectsByFqnIgnoreCase" -> findIgnoreCase(String.valueOf(a[1])); //$NON-NLS-1$
                case "getObjectByUri" -> bmObjectsByUri.get(a[0]); //$NON-NLS-1$
                default -> null;
            });

            IBmTransaction readTx = proxy(IBmTransaction.class, (p, m, a) -> switch (m.getName()) {
                case "toTransactionObject" -> a[0]; //$NON-NLS-1$
                case "getTopObjectByFqn" -> bmTopObjectsByFqn.get(String.valueOf(a[0])); //$NON-NLS-1$
                case "getTopObjectsByFqnIgnoreCase" -> findIgnoreCase(String.valueOf(a[0])); //$NON-NLS-1$
                case "getObjectByUri" -> bmObjectsByUri.get(a[0]); //$NON-NLS-1$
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
                case "getBmNamespace" -> bmNamespace; //$NON-NLS-1$
                case "forceExport" -> { //$NON-NLS-1$
                    if (a[1] instanceof List<?> list) {
                        List<String> copy = new ArrayList<>();
                        for (Object item : list) {
                            copy.add(String.valueOf(item));
                        }
                        exportedTargetBatches.add(copy);
                    } else if (a[1] instanceof String s) {
                        exportedTargetBatches.add(List.of(s));
                    }
                    yield Boolean.TRUE;
                }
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

            EdtServiceGateway astGateway = new EdtServiceGateway() {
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
            };
            inspectorService = new EdtMetadataInspectorService(astGateway, new ProjectReadinessChecker(astGateway));
            extensionService = new EdtExtensionService();
        }

        private java.util.Iterator<IBmObject> findIgnoreCase(String fqn) {
            List<IBmObject> matches = new ArrayList<>();
            for (Map.Entry<String, IBmObject> entry : bmTopObjectsByFqn.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(fqn)) {
                    matches.add(entry.getValue());
                }
            }
            return matches.isEmpty() ? Collections.emptyIterator() : matches.iterator();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void updateSubsystemContentPreservesExternalDataSourceTablesAndAddsNewObjectsRoundTrip() {
        Fixture f = new Fixture();
        // Seed Subsystem.смк_СлужебноеSminex with the 6 ExternalDataSource tables from uso_project.
        for (String tableName : USO_TABLE_NAMES) {
            f.subsystem.getContent().add(f.tables.get(tableName));
        }

        // Inspect Subsystem first and verify inspect_metadata produces full round-trippable FQNs.
        MetadataDetailsResult inspected = f.inspectorService.getMetadataDetails(
                new MetadataDetailsRequest(PROJECT_NAME, List.of(SUBSYSTEM_FQN), false, "ru")); //$NON-NLS-1$
        assertEquals(1, inspected.getNodes().size());
        Object rawContent = inspected.getNodes().get(0).getProperties().get("content"); //$NON-NLS-1$
        assertTrue("Expected content list in inspect_metadata result", rawContent instanceof List<?>); //$NON-NLS-1$
        List<String> inspectedContent = new ArrayList<>((List<String>) rawContent);
        assertEquals(USO_TABLE_NAMES.size(), inspectedContent.size());
        for (int i = 0; i < USO_TABLE_NAMES.size(); i++) {
            assertEquals(EDS_FQN + ".Table." + USO_TABLE_NAMES.get(i), inspectedContent.get(i)); //$NON-NLS-1$
        }

        // Append the 3 new objects from the reported uso_project scenario and save via update_metadata.
        inspectedContent.add("Enum.смк_СостоянияЗаданийТСД"); //$NON-NLS-1$
        inspectedContent.add("InformationRegister.смк_СостоянияЗаданийТСД"); //$NON-NLS-1$
        inspectedContent.add("CommonModule.смк_ОбменЗаданиямиТСД"); //$NON-NLS-1$

        MetadataOperationResult result = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                SUBSYSTEM_FQN,
                Map.of("set", Map.of("content", inspectedContent)))); //$NON-NLS-1$ //$NON-NLS-2$

        assertTrue(result.success());
        assertEquals(USO_TABLE_NAMES.size() + 3, f.subsystem.getContent().size());
        for (int i = 0; i < USO_TABLE_NAMES.size(); i++) {
            assertSame(f.tables.get(USO_TABLE_NAMES.get(i)), f.subsystem.getContent().get(i));
        }
        assertSame(f.tsdStatesEnum, f.subsystem.getContent().get(USO_TABLE_NAMES.size()));
        assertSame(f.tsdStatesRegister, f.subsystem.getContent().get(USO_TABLE_NAMES.size() + 1));
        assertSame(f.tsdExchangeModule, f.subsystem.getContent().get(USO_TABLE_NAMES.size() + 2));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void updateSubsystemContentSupportsCubeDimensionTableFunctionNestedSubsystemAndRussianAliases() {
        Fixture f = new Fixture();

        List<String> contentFqns = List.of(
                "ВнешнийИсточникДанных." + EDS_NAME + ".Таблица.dbo_vPredecessors", //$NON-NLS-1$ //$NON-NLS-2$
                EDS_FQN + ".Cube.АналитикаПроектов", //$NON-NLS-1$
                "ВнешнийИсточникДанных." + EDS_NAME + ".Куб.АналитикаПроектов.ТаблицаИзмерения.ПроектыИзмерение", //$NON-NLS-1$ //$NON-NLS-2$
                "ВнешнийИсточникДанных." + EDS_NAME + ".Функция.ПолучитьВерсию", //$NON-NLS-1$ //$NON-NLS-2$
                CHILD_SUBSYSTEM_FQN);

        MetadataOperationResult result = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                SUBSYSTEM_FQN,
                Map.of("set", Map.of("content", contentFqns)))); //$NON-NLS-1$ //$NON-NLS-2$

        assertTrue(result.success());
        assertEquals(5, f.subsystem.getContent().size());
        assertSame(f.tables.get("dbo_vPredecessors"), f.subsystem.getContent().get(0)); //$NON-NLS-1$
        assertSame(f.cube, f.subsystem.getContent().get(1));
        assertSame(f.dimensionTable, f.subsystem.getContent().get(2));
        assertSame(f.function, f.subsystem.getContent().get(3));
        assertSame(f.childSubsystem, f.subsystem.getContent().get(4));

        // Verify inspector formats all of them back to canonical round-trippable FQNs.
        MetadataDetailsResult details = f.inspectorService.getMetadataDetails(
                new MetadataDetailsRequest(PROJECT_NAME, List.of(SUBSYSTEM_FQN), false, "ru")); //$NON-NLS-1$
        List<String> formatted = (List<String>) details.getNodes().get(0).getProperties().get("content"); //$NON-NLS-1$
        assertEquals(List.of(
                EDS_FQN + ".Table.dbo_vPredecessors", //$NON-NLS-1$
                EDS_FQN + ".Cube.АналитикаПроектов", //$NON-NLS-1$
                EDS_FQN + ".Cube.АналитикаПроектов.DimensionTable.ПроектыИзмерение", //$NON-NLS-1$
                EDS_FQN + ".Function.ПолучитьВерсию", //$NON-NLS-1$
                CHILD_SUBSYSTEM_FQN), formatted);
    }

    @Test
    public void updateMetadataDirectExternalDataSourceChildrenAndExportTargets() {
        Fixture f = new Fixture();

        // 1. Direct update on Table (with Russian alias) exports Table + ExternalDataSource + Configuration.
        String russianTableFqn = "ВнешнийИсточникДанных." + EDS_NAME + ".Таблица.dbo_vPredecessors"; //$NON-NLS-1$ //$NON-NLS-2$
        MetadataOperationResult tableResult = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                russianTableFqn,
                Map.of("set", Map.of("comment", "Обновлено для таблицы")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(tableResult.success());
        assertEquals("Обновлено для таблицы", f.tables.get("dbo_vPredecessors").getComment()); //$NON-NLS-1$ //$NON-NLS-2$
        List<String> tableExports = f.exportedTargetBatches.get(0);
        assertTrue("Expected Table FQN in exports: " + tableExports, //$NON-NLS-1$
                tableExports.contains(EDS_FQN + ".Table.dbo_vPredecessors")); //$NON-NLS-1$
        assertTrue("Expected ExternalDataSource FQN in exports: " + tableExports, //$NON-NLS-1$
                tableExports.contains(EDS_FQN));
        assertTrue("Expected Configuration in exports: " + tableExports, //$NON-NLS-1$
                tableExports.contains("Configuration")); //$NON-NLS-1$

        // 2. Direct update on DimensionTable exports DimensionTable + Cube + ExternalDataSource + Configuration.
        String dtFqn = EDS_FQN + ".Cube.АналитикаПроектов.DimensionTable.ПроектыИзмерение"; //$NON-NLS-1$
        MetadataOperationResult dtResult = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                dtFqn,
                Map.of("set", Map.of("comment", "Обновлено для таблицы измерения")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(dtResult.success());
        assertEquals("Обновлено для таблицы измерения", f.dimensionTable.getComment()); //$NON-NLS-1$
        List<String> dtExports = f.exportedTargetBatches.get(1);
        assertTrue("Expected DimensionTable FQN in exports: " + dtExports, dtExports.contains(dtFqn)); //$NON-NLS-1$
        assertTrue("Expected Cube FQN in exports: " + dtExports, //$NON-NLS-1$
                dtExports.contains(EDS_FQN + ".Cube.АналитикаПроектов")); //$NON-NLS-1$
        assertTrue("Expected ExternalDataSource FQN in exports: " + dtExports, dtExports.contains(EDS_FQN)); //$NON-NLS-1$

        // 3. Direct update on contained Function exports parent ExternalDataSource + Configuration.
        String fnFqn = EDS_FQN + ".Function.ПолучитьВерсию"; //$NON-NLS-1$
        MetadataOperationResult fnResult = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                fnFqn,
                Map.of("set", Map.of("comment", "Функция источника")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(fnResult.success());
        assertEquals("Функция источника", f.function.getComment()); //$NON-NLS-1$
        List<String> fnExports = f.exportedTargetBatches.get(2);
        assertTrue("Expected ExternalDataSource FQN in exports: " + fnExports, fnExports.contains(EDS_FQN)); //$NON-NLS-1$
        assertFalse("Contained Function does not have its own top-level export target: " + fnExports, //$NON-NLS-1$
                fnExports.contains(fnFqn));

        // 4. Direct update on Table.Field (Russian alias) exports Table + ExternalDataSource + Configuration.
        String russianFieldFqn = "ВнешнийИсточникДанных." + EDS_NAME //$NON-NLS-1$
                + ".Таблица.dbo_vPredecessors.Поле.ИдентификаторПроекта"; //$NON-NLS-1$
        MetadataOperationResult fieldResult = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                russianFieldFqn,
                Map.of("set", Map.of("comment", "Поле таблицы")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(fieldResult.success());
        assertEquals("Поле таблицы", f.predecessorField.getComment()); //$NON-NLS-1$
        List<String> fieldExports = f.exportedTargetBatches.get(3);
        assertTrue("Expected owning Table FQN in exports: " + fieldExports, //$NON-NLS-1$
                fieldExports.contains(EDS_FQN + ".Table.dbo_vPredecessors")); //$NON-NLS-1$
        assertTrue("Expected ExternalDataSource FQN in exports: " + fieldExports, //$NON-NLS-1$
                fieldExports.contains(EDS_FQN));
    }

    @Test
    public void proxyInExternalDataSourceTablesFallsBackToBmTransactionLookup() {
        Fixture f = new Fixture();
        Table realTable = f.tables.get("dbo_vPredecessors"); //$NON-NLS-1$
        String tableFqn = EDS_FQN + ".Table.dbo_vPredecessors"; //$NON-NLS-1$

        // Replace real table in ExternalDataSource.tables with an unresolved EMF proxy (no name).
        Table unresolvedProxy = MdClassFactory.eINSTANCE.createTable();
        ((InternalEObject) unresolvedProxy).eSetProxyURI(URI.createURI("bm://test#" + tableFqn)); //$NON-NLS-1$
        assertTrue(unresolvedProxy.eIsProxy());
        f.externalDataSource.getTables().clear();
        f.externalDataSource.getTables().add(unresolvedProxy);

        // Also seed Subsystem.content with an unresolved proxy so we verify replacing proxy content works.
        f.subsystem.getContent().add(unresolvedProxy);

        // Register real table in BM top-object index (simulating live EDT BM transaction lookup).
        f.bmTopObjectsByFqn.put(tableFqn, (IBmObject) realTable);

        // 1. Update Subsystem.content referencing the proxied Table + adding a new Enum.
        MetadataOperationResult result = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                SUBSYSTEM_FQN,
                Map.of("set", Map.of("content", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        tableFqn,
                        "Enum.смк_СостоянияЗаданийТСД"))))); //$NON-NLS-1$

        assertTrue(result.success());
        assertEquals(2, f.subsystem.getContent().size());
        assertSame(realTable, f.subsystem.getContent().get(0));
        assertSame(f.tsdStatesEnum, f.subsystem.getContent().get(1));

        // 2. Direct update on Table.Field through the proxied Table resolves via BM top-object prefix + containment walk.
        MetadataOperationResult fieldResult = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                tableFqn + ".Field.ИдентификаторПроекта", //$NON-NLS-1$
                Map.of("set", Map.of("comment", "Через BM fallback")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(fieldResult.success());
        assertEquals("Через BM fallback", f.predecessorField.getComment()); //$NON-NLS-1$

        // 3. Inspector also resolves the proxied Table directly via BM readTx.getTopObjectByFqn.
        MetadataDetailsResult details = f.inspectorService.getMetadataDetails(
                new MetadataDetailsRequest(PROJECT_NAME, List.of(tableFqn), false, "ru")); //$NON-NLS-1$
        assertEquals(1, details.getNodes().size());
        assertEquals("Table", details.getNodes().get(0).getType()); //$NON-NLS-1$
        assertEquals("dbo_vPredecessors", details.getNodes().get(0).getName()); //$NON-NLS-1$
        assertFalse(Boolean.FALSE.equals(details.getNodes().get(0).getProperties().get("exists"))); //$NON-NLS-1$
    }

    @Test
    public void proxyInExternalDataSourceTablesResolvesViaTransactionUriLookup() {
        Fixture f = new Fixture();
        Table realTable = f.tables.get("dbo_vMSprojects"); //$NON-NLS-1$
        String tableFqn = EDS_FQN + ".Table.dbo_vMSprojects"; //$NON-NLS-1$
        URI proxyUri = URI.createURI("bm://test/ns/table/42"); //$NON-NLS-1$

        Table unresolvedProxy = MdClassFactory.eINSTANCE.createTable();
        ((InternalEObject) unresolvedProxy).eSetProxyURI(proxyUri);
        f.externalDataSource.getTables().clear();
        f.externalDataSource.getTables().add(unresolvedProxy);
        f.bmObjectsByUri.put(proxyUri, (IBmObject) realTable);

        MetadataOperationResult result = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                SUBSYSTEM_FQN,
                Map.of("set", Map.of("content", List.of(tableFqn))))); //$NON-NLS-1$ //$NON-NLS-2$

        assertTrue(result.success());
        assertEquals(1, f.subsystem.getContent().size());
        assertSame(realTable, f.subsystem.getContent().get(0));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void inspectorExtractsFqnFromUnresolvedBmUriProxyInSubsystemContent() {
        Fixture f = new Fixture();
        String tableFqn = EDS_FQN + ".Table.dbo_vPredecessors"; //$NON-NLS-1$
        Table unresolvedBmProxy = MdClassFactory.eINSTANCE.createTable();
        ((InternalEObject) unresolvedBmProxy).eSetProxyURI(BmUriUtil.createTopBmObjectUri("TestNs", tableFqn)); //$NON-NLS-1$
        assertTrue(unresolvedBmProxy.eIsProxy());
        f.subsystem.getContent().add(unresolvedBmProxy);

        MetadataDetailsResult details = f.inspectorService.getMetadataDetails(
                new MetadataDetailsRequest(PROJECT_NAME, List.of(SUBSYSTEM_FQN), false, "ru")); //$NON-NLS-1$
        assertEquals(1, details.getNodes().size());
        List<String> formatted = (List<String>) details.getNodes().get(0).getProperties().get("content"); //$NON-NLS-1$
        assertEquals(List.of(tableFqn), formatted);
    }

    @Test
    public void inspectorDirectlyInspectsExternalDataSourceHierarchyEnAndRu() {
        Fixture f = new Fixture();
        List<String> fqns = List.of(
                EDS_FQN + ".Table.dbo_vPredecessors", //$NON-NLS-1$
                "ВнешнийИсточникДанных." + EDS_NAME + ".Куб.АналитикаПроектов", //$NON-NLS-1$ //$NON-NLS-2$
                EDS_FQN + ".Cube.АналитикаПроектов.DimensionTable.ПроектыИзмерение", //$NON-NLS-1$
                "ВнешнийИсточникДанных." + EDS_NAME + ".Функция.ПолучитьВерсию", //$NON-NLS-1$ //$NON-NLS-2$
                EDS_FQN + ".Table.dbo_vPredecessors.Field.ИдентификаторПроекта", //$NON-NLS-1$
                EDS_FQN + ".Cube.АналитикаПроектов.DimensionTable.ПроектыИзмерение.Поле.КодПроекта"); //$NON-NLS-1$

        MetadataDetailsResult details = f.inspectorService.getMetadataDetails(
                new MetadataDetailsRequest(PROJECT_NAME, fqns, false, "ru")); //$NON-NLS-1$

        assertEquals(fqns.size(), details.getNodes().size());
        assertEquals("Table", details.getNodes().get(0).getType()); //$NON-NLS-1$
        assertEquals("dbo_vPredecessors", details.getNodes().get(0).getName()); //$NON-NLS-1$
        assertEquals("Cube", details.getNodes().get(1).getType()); //$NON-NLS-1$
        assertEquals("АналитикаПроектов", details.getNodes().get(1).getName()); //$NON-NLS-1$
        assertEquals("DimensionTable", details.getNodes().get(2).getType()); //$NON-NLS-1$
        assertEquals("ПроектыИзмерение", details.getNodes().get(2).getName()); //$NON-NLS-1$
        assertEquals("Function", details.getNodes().get(3).getType()); //$NON-NLS-1$
        assertEquals("ПолучитьВерсию", details.getNodes().get(3).getName()); //$NON-NLS-1$
        assertEquals("Field", details.getNodes().get(4).getType()); //$NON-NLS-1$
        assertEquals("ИдентификаторПроекта", details.getNodes().get(4).getName()); //$NON-NLS-1$
        assertEquals("Field", details.getNodes().get(5).getType()); //$NON-NLS-1$
        assertEquals("КодПроекта", details.getNodes().get(5).getName()); //$NON-NLS-1$
        for (MetadataNode node : details.getNodes()) {
            assertFalse("Expected node to exist: " + node.getPath(), //$NON-NLS-1$
                    Boolean.FALSE.equals(node.getProperties().get("exists"))); //$NON-NLS-1$
        }
    }

    @Test
    public void childrenOpsAndNestedChildrenDetectionHandleExternalDataSourceChildren() throws Exception {
        Fixture f = new Fixture();
        String tableFqn = EDS_FQN + ".Table.dbo_vPredecessors"; //$NON-NLS-1$

        // children_ops set on Table succeeds and exports both Table and ExternalDataSource.
        MetadataOperationResult setResult = f.service.updateMetadata(new UpdateMetadataRequest(
                PROJECT_NAME,
                EDS_FQN,
                Map.of("children_ops", List.of( //$NON-NLS-1$
                        Map.of("op", "set", "child_fqn", tableFqn, //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                                "set", Map.of("comment", "Через children_ops")))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(setResult.success());
        assertEquals("Через children_ops", f.tables.get("dbo_vPredecessors").getComment()); //$NON-NLS-1$ //$NON-NLS-2$
        List<String> exported = f.exportedTargetBatches.get(0);
        assertTrue("Expected Table FQN in exports: " + exported, exported.contains(tableFqn)); //$NON-NLS-1$
        assertTrue("Expected ExternalDataSource FQN in exports: " + exported, exported.contains(EDS_FQN)); //$NON-NLS-1$

        // children_ops rename/delete on Table (independent BM top object) rejected with actionable error.
        MetadataOperationException renameEx = assertThrows(MetadataOperationException.class, () ->
                f.service.updateMetadata(new UpdateMetadataRequest(
                        PROJECT_NAME,
                        EDS_FQN,
                        Map.of("children_ops", List.of( //$NON-NLS-1$
                                Map.of("op", "rename", "child_fqn", tableFqn, "new_name", "NewTbl")))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
        assertEquals(MetadataOperationCode.INVALID_METADATA_CHANGE, renameEx.getCode());
        assertTrue(renameEx.getMessage().contains("edt_rename_metadata")); //$NON-NLS-1$

        MetadataOperationException deleteEx = assertThrows(MetadataOperationException.class, () ->
                f.service.updateMetadata(new UpdateMetadataRequest(
                        PROJECT_NAME,
                        EDS_FQN,
                        Map.of("children_ops", List.of( //$NON-NLS-1$
                                Map.of("op", "delete", "child_fqn", tableFqn)))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(MetadataOperationCode.INVALID_METADATA_CHANGE, deleteEx.getCode());
        assertTrue(deleteEx.getMessage().contains("delete_metadata")); //$NON-NLS-1$

        // Missing table returns METADATA_NOT_FOUND (no false positives).
        MetadataOperationException missingEx = assertThrows(MetadataOperationException.class, () ->
                f.service.updateMetadata(new UpdateMetadataRequest(
                        PROJECT_NAME,
                        SUBSYSTEM_FQN,
                        Map.of("set", Map.of("content", List.of(EDS_FQN + ".Table.MissingTable")))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(MetadataOperationCode.METADATA_NOT_FOUND, missingEx.getCode());

        // hasNestedMetadataChildren detects ExternalDataSource and Cube non-containment children.
        Method hasChildren = EdtMetadataService.class.getDeclaredMethod("hasNestedMetadataChildren", MdObject.class); //$NON-NLS-1$
        hasChildren.setAccessible(true);
        assertTrue((Boolean) hasChildren.invoke(f.service, f.externalDataSource));
        assertTrue((Boolean) hasChildren.invoke(f.service, f.cube));
        assertFalse((Boolean) hasChildren.invoke(f.service, f.function));

        // EdtExtensionService resolves nested ExternalDataSource children (EN + RU).
        Method extResolve = EdtExtensionService.class.getDeclaredMethod("resolveByFqn", Configuration.class, String.class); //$NON-NLS-1$
        extResolve.setAccessible(true);
        assertSame(f.tables.get("dbo_vPredecessors"), //$NON-NLS-1$
                extResolve.invoke(f.extensionService, f.configuration, tableFqn));
        assertSame(f.dimensionTable,
                extResolve.invoke(f.extensionService, f.configuration,
                        "ВнешнийИсточникДанных." + EDS_NAME + ".Куб.АналитикаПроектов.ТаблицаИзмерения.ПроектыИзмерение")); //$NON-NLS-1$ //$NON-NLS-2$
        assertSame(f.function,
                extResolve.invoke(f.extensionService, f.configuration,
                        "ВнешнийИсточникДанных." + EDS_NAME + ".Функция.ПолучитьВерсию")); //$NON-NLS-1$ //$NON-NLS-2$
        assertNotNull(extResolve.invoke(f.extensionService, f.configuration,
                EDS_FQN + ".Table.dbo_vPredecessors.Поле.ИдентификаторПроекта")); //$NON-NLS-1$
    }
}

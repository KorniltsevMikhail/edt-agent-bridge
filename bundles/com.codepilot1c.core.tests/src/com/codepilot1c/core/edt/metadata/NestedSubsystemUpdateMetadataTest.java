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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.eclipse.core.resources.IProject;
import org.junit.Test;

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
import com._1c.g5.v8.dt.metadata.mdclass.Catalog;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.Document;
import com._1c.g5.v8.dt.metadata.mdclass.MdClassFactory;
import com._1c.g5.v8.dt.metadata.mdclass.MdObject;
import com._1c.g5.v8.dt.metadata.mdclass.Subsystem;
import com._1c.g5.v8.dt.platform.version.Version;
import com.codepilot1c.core.edt.ast.EdtMetadataInspectorService;
import com.codepilot1c.core.edt.ast.EdtServiceGateway;
import com.codepilot1c.core.edt.ast.MetadataDetailsRequest;
import com.codepilot1c.core.edt.ast.MetadataDetailsResult;
import com.codepilot1c.core.edt.ast.MetadataNode;
import com.codepilot1c.core.edt.ast.ProjectReadinessChecker;

/**
 * Verifies nested {@link Subsystem} resolution, {@code update_metadata} via both {@code target_fqn}
 * and {@code children_ops}, BM top-object export target propagation, and metadata inspection.
 */
public class NestedSubsystemUpdateMetadataTest {

    private static final String PROJECT_NAME = "TestCfg"; //$NON-NLS-1$
    private static final String PARENT_SUBSYSTEM_NAME = "РодительскаяПодсистема"; //$NON-NLS-1$
    private static final String CHILD_SUBSYSTEM_NAME = "ВложеннаяПодсистема"; //$NON-NLS-1$
    private static final String GRANDCHILD_SUBSYSTEM_NAME = "ПодчиненнаяПодсистема"; //$NON-NLS-1$
    private static final String PARENT_FQN = "Subsystem." + PARENT_SUBSYSTEM_NAME; //$NON-NLS-1$
    private static final String CHILD_FQN = PARENT_FQN + ".Subsystem." + CHILD_SUBSYSTEM_NAME; //$NON-NLS-1$
    private static final String GRANDCHILD_FQN = CHILD_FQN + ".Subsystem." + GRANDCHILD_SUBSYSTEM_NAME; //$NON-NLS-1$

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler);
    }

    private static final class Fixture {
        final Configuration configuration;
        final Subsystem parentSubsystem;
        final Subsystem childSubsystem;
        final Subsystem grandchildSubsystem;
        final Catalog catalog;
        final Document document;
        final List<List<String>> exportedTargetBatches = new ArrayList<>();
        final IProject project;
        final IDtProject dtProject;
        final EdtMetadataService service;
        final EdtMetadataInspectorService inspectorService;

        Fixture() {
            configuration = MdClassFactory.eINSTANCE.createConfiguration();
            configuration.setName("Конфигурация"); //$NON-NLS-1$
            configuration.setUuid(UUID.randomUUID());

            parentSubsystem = MdClassFactory.eINSTANCE.createSubsystem();
            parentSubsystem.setName(PARENT_SUBSYSTEM_NAME);
            parentSubsystem.setUuid(UUID.randomUUID());

            childSubsystem = MdClassFactory.eINSTANCE.createSubsystem();
            childSubsystem.setName(CHILD_SUBSYSTEM_NAME);
            childSubsystem.setUuid(UUID.randomUUID());
            childSubsystem.getSynonym().put("ru", "Вложенная подсистема"); //$NON-NLS-1$ //$NON-NLS-2$
            childSubsystem.setParentSubsystem(parentSubsystem);

            grandchildSubsystem = MdClassFactory.eINSTANCE.createSubsystem();
            grandchildSubsystem.setName(GRANDCHILD_SUBSYSTEM_NAME);
            grandchildSubsystem.setUuid(UUID.randomUUID());
            grandchildSubsystem.setParentSubsystem(childSubsystem);

            childSubsystem.getSubsystems().add(grandchildSubsystem);
            parentSubsystem.getSubsystems().add(childSubsystem);
            configuration.getSubsystems().add(parentSubsystem);

            catalog = MdClassFactory.eINSTANCE.createCatalog();
            catalog.setName("Товары"); //$NON-NLS-1$
            catalog.setUuid(UUID.randomUUID());
            configuration.getCatalogs().add(catalog);

            document = MdClassFactory.eINSTANCE.createDocument();
            document.setName("ЗаказКлиента"); //$NON-NLS-1$
            document.setUuid(UUID.randomUUID());
            configuration.getDocuments().add(document);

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

            IBmPlatformTransaction writeTx = proxy(IBmPlatformTransaction.class, (p, m, a) -> {
                if ("toTransactionObject".equals(m.getName())) { //$NON-NLS-1$
                    return a[0];
                }
                return null;
            });

            IBmTransaction readTx = proxy(IBmTransaction.class, (p, m, a) -> {
                if ("toTransactionObject".equals(m.getName())) { //$NON-NLS-1$
                    return a[0];
                }
                return null;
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
        }
    }

    @Test
    public void updateMetadataViaDirectNestedSubsystemTargetFqn() {
        Fixture f = new Fixture();

        UpdateMetadataRequest request = new UpdateMetadataRequest(
                PROJECT_NAME,
                CHILD_FQN,
                Map.of("set", Map.of( //$NON-NLS-1$
                        "synonym", "Вложенная подсистема (обновлено)", //$NON-NLS-1$ //$NON-NLS-2$
                        "includeInCommandInterface", Boolean.TRUE, //$NON-NLS-1$
                        "content", List.of("Catalog.Товары", "Document.ЗаказКлиента")))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

        MetadataOperationResult result = f.service.updateMetadata(request);

        assertTrue(result.success());
        assertEquals(CHILD_FQN, result.fqn());
        assertEquals(CHILD_SUBSYSTEM_NAME, result.name());
        assertEquals("Вложенная подсистема (обновлено)", f.childSubsystem.getSynonym().get("ru")); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(f.childSubsystem.isIncludeInCommandInterface());
        assertEquals(2, f.childSubsystem.getContent().size());
        assertSame(f.catalog, f.childSubsystem.getContent().get(0));
        assertSame(f.document, f.childSubsystem.getContent().get(1));

        assertEquals(1, f.exportedTargetBatches.size());
        List<String> exported = f.exportedTargetBatches.get(0);
        assertTrue("Expected nested subsystem FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(CHILD_FQN));
        assertTrue("Expected parent subsystem FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(PARENT_FQN));
        assertTrue("Expected Configuration in export targets: " + exported, //$NON-NLS-1$
                exported.contains("Configuration")); //$NON-NLS-1$
    }

    @Test
    public void updateMetadataSupportsDeeplyNestedAndRussianSubsystemFqn() {
        Fixture f = new Fixture();

        String russianGrandchildFqn = "Подсистема." + PARENT_SUBSYSTEM_NAME //$NON-NLS-1$
                + ".Подсистема." + CHILD_SUBSYSTEM_NAME //$NON-NLS-1$
                + ".Подсистема." + GRANDCHILD_SUBSYSTEM_NAME; //$NON-NLS-1$
        UpdateMetadataRequest request = new UpdateMetadataRequest(
                PROJECT_NAME,
                russianGrandchildFqn,
                Map.of("set", Map.of( //$NON-NLS-1$
                        "synonym", "Подчиненная подсистема", //$NON-NLS-1$ //$NON-NLS-2$
                        "content", List.of("Document.ЗаказКлиента")))); //$NON-NLS-1$ //$NON-NLS-2$

        MetadataOperationResult result = f.service.updateMetadata(request);

        assertTrue(result.success());
        assertEquals("Подчиненная подсистема", f.grandchildSubsystem.getSynonym().get("ru")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, f.grandchildSubsystem.getContent().size());
        assertSame(f.document, f.grandchildSubsystem.getContent().get(0));

        List<String> exported = f.exportedTargetBatches.get(0);
        assertTrue("Expected canonical grandchild FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(GRANDCHILD_FQN));
        assertTrue("Expected canonical child FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(CHILD_FQN));
        assertTrue("Expected canonical parent FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(PARENT_FQN));
    }

    @Test
    public void updateMetadataViaParentChildrenOpsMutatesAndExportsNestedSubsystem() {
        Fixture f = new Fixture();

        UpdateMetadataRequest request = new UpdateMetadataRequest(
                PROJECT_NAME,
                PARENT_FQN,
                Map.of("children_ops", List.of( //$NON-NLS-1$
                        Map.of(
                                "op", "set", //$NON-NLS-1$ //$NON-NLS-2$
                                "child_fqn", CHILD_FQN, //$NON-NLS-1$
                                "set", Map.of( //$NON-NLS-1$
                                        "synonym", "Вложенная подсистема (children_ops)", //$NON-NLS-1$ //$NON-NLS-2$
                                        "content", List.of("Catalog.Товары")), //$NON-NLS-1$ //$NON-NLS-2$
                                "children_ops", List.of( //$NON-NLS-1$
                                        Map.of(
                                                "op", "update", //$NON-NLS-1$ //$NON-NLS-2$
                                                "child_fqn", GRANDCHILD_FQN, //$NON-NLS-1$
                                                "set", Map.of("comment", "Вложенная 3-го уровня"))))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

        MetadataOperationResult result = f.service.updateMetadata(request);

        assertTrue(result.success());
        assertEquals("Вложенная подсистема (children_ops)", f.childSubsystem.getSynonym().get("ru")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, f.childSubsystem.getContent().size());
        assertSame(f.catalog, f.childSubsystem.getContent().get(0));
        assertEquals("Вложенная 3-го уровня", f.grandchildSubsystem.getComment()); //$NON-NLS-1$

        List<String> exported = f.exportedTargetBatches.get(0);
        assertTrue("Expected parent subsystem FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(PARENT_FQN));
        assertTrue("Expected child subsystem FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(CHILD_FQN));
        assertTrue("Expected grandchild subsystem FQN in export targets: " + exported, //$NON-NLS-1$
                exported.contains(GRANDCHILD_FQN));
    }

    @Test
    public void childrenOpsRejectsRenameAndDeleteOfNestedSubsystemWithActionableError() {
        Fixture f = new Fixture();

        MetadataOperationException renameEx = assertThrows(MetadataOperationException.class, () ->
                f.service.updateMetadata(new UpdateMetadataRequest(
                        PROJECT_NAME,
                        PARENT_FQN,
                        Map.of("children_ops", List.of( //$NON-NLS-1$
                                Map.of("op", "rename", "child_fqn", CHILD_FQN, "new_name", "НовоеИмя")))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
        assertEquals(MetadataOperationCode.INVALID_METADATA_CHANGE, renameEx.getCode());
        assertTrue(renameEx.getMessage().contains("edt_rename_metadata")); //$NON-NLS-1$

        MetadataOperationException deleteEx = assertThrows(MetadataOperationException.class, () ->
                f.service.updateMetadata(new UpdateMetadataRequest(
                        PROJECT_NAME,
                        PARENT_FQN,
                        Map.of("children_ops", List.of( //$NON-NLS-1$
                                Map.of("op", "delete", "child_fqn", CHILD_FQN)))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(MetadataOperationCode.INVALID_METADATA_CHANGE, deleteEx.getCode());
        assertTrue(deleteEx.getMessage().contains("delete_metadata")); //$NON-NLS-1$
    }

    @Test
    public void updateMetadataReturnsNotFoundForMissingNestedSubsystem() {
        Fixture f = new Fixture();

        MetadataOperationException ex = assertThrows(MetadataOperationException.class, () ->
                f.service.updateMetadata(new UpdateMetadataRequest(
                        PROJECT_NAME,
                        PARENT_FQN + ".Subsystem.НесуществующаяПодсистема", //$NON-NLS-1$
                        Map.of("set", Map.of("comment", "x"))))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(MetadataOperationCode.METADATA_NOT_FOUND, ex.getCode());
    }

    @Test
    public void hasNestedMetadataChildrenDetectsNestedSubsystems() throws Exception {
        Fixture f = new Fixture();
        Method method = EdtMetadataService.class.getDeclaredMethod("hasNestedMetadataChildren", MdObject.class); //$NON-NLS-1$
        method.setAccessible(true);
        assertTrue((Boolean) method.invoke(f.service, f.parentSubsystem));
        assertTrue((Boolean) method.invoke(f.service, f.childSubsystem));
        assertFalse((Boolean) method.invoke(f.service, f.grandchildSubsystem));
    }

    @Test
    public void metadataInspectorResolvesNestedSubsystemDetails() {
        Fixture f = new Fixture();
        f.childSubsystem.getContent().add(f.catalog);

        MetadataDetailsResult details = f.inspectorService.getMetadataDetails(
                new MetadataDetailsRequest(PROJECT_NAME, List.of(CHILD_FQN, GRANDCHILD_FQN), false, "ru")); //$NON-NLS-1$

        assertEquals(2, details.getNodes().size());
        MetadataNode childNode = details.getNodes().get(0);
        assertEquals("Subsystem", childNode.getType()); //$NON-NLS-1$
        assertEquals(CHILD_SUBSYSTEM_NAME, childNode.getName());
        assertFalse(Boolean.FALSE.equals(childNode.getProperties().get("exists"))); //$NON-NLS-1$
        assertNotNull(childNode.getProperties().get("synonym")); //$NON-NLS-1$

        MetadataNode grandchildNode = details.getNodes().get(1);
        assertEquals("Subsystem", grandchildNode.getType()); //$NON-NLS-1$
        assertEquals(GRANDCHILD_SUBSYSTEM_NAME, grandchildNode.getName());
        assertFalse(Boolean.FALSE.equals(grandchildNode.getProperties().get("exists"))); //$NON-NLS-1$
    }
}

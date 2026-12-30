package com.codepilot1c.core.edt.rights;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.eclipse.core.resources.IProject;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.InternalEObject;
import org.junit.Test;

import com._1c.g5.v8.bm.core.BmUriUtil;
import com._1c.g5.v8.bm.core.IBmNamespace;
import com._1c.g5.v8.bm.core.IBmObject;
import com._1c.g5.v8.bm.core.IBmPlatformTransaction;
import com._1c.g5.v8.bm.core.IBmTransaction;
import com._1c.g5.v8.bm.integration.IBmSingleNamespaceTask;
import com._1c.g5.v8.dt.core.platform.IBmModelManager;
import com._1c.g5.v8.dt.core.platform.IConfigurationProvider;
import com._1c.g5.v8.dt.mcore.DerivedField;
import com._1c.g5.v8.dt.mcore.Field;
import com._1c.g5.v8.dt.mcore.McoreFactory;
import com._1c.g5.v8.dt.mcore.McorePackage;
import com._1c.g5.v8.dt.mcore.StandardTabularPart;
import com._1c.g5.v8.dt.metadata.mdclass.AccountingFlag;
import com._1c.g5.v8.dt.metadata.mdclass.AddressingAttribute;
import com._1c.g5.v8.dt.metadata.mdclass.CalculationRegister;
import com._1c.g5.v8.dt.metadata.mdclass.Catalog;
import com._1c.g5.v8.dt.metadata.mdclass.CatalogAttribute;
import com._1c.g5.v8.dt.metadata.mdclass.CatalogTabularSection;
import com._1c.g5.v8.dt.metadata.mdclass.ChartOfAccounts;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.Cube;
import com._1c.g5.v8.dt.metadata.mdclass.Dimension;
import com._1c.g5.v8.dt.metadata.mdclass.DimensionTable;
import com._1c.g5.v8.dt.metadata.mdclass.Document;
import com._1c.g5.v8.dt.metadata.mdclass.DocumentCommand;
import com._1c.g5.v8.dt.metadata.mdclass.ExtDimensionAccountingFlag;
import com._1c.g5.v8.dt.metadata.mdclass.ExternalDataSource;
import com._1c.g5.v8.dt.metadata.mdclass.Function;
import com._1c.g5.v8.dt.metadata.mdclass.HTTPService;
import com._1c.g5.v8.dt.metadata.mdclass.InformationRegister;
import com._1c.g5.v8.dt.metadata.mdclass.InformationRegisterDimension;
import com._1c.g5.v8.dt.metadata.mdclass.InformationRegisterResource;
import com._1c.g5.v8.dt.metadata.mdclass.IntegrationService;
import com._1c.g5.v8.dt.metadata.mdclass.IntegrationServiceChannel;
import com._1c.g5.v8.dt.metadata.mdclass.MdClassFactory;
import com._1c.g5.v8.dt.metadata.mdclass.MdClassPackage;
import com._1c.g5.v8.dt.metadata.mdclass.Method;
import com._1c.g5.v8.dt.metadata.mdclass.Operation;
import com._1c.g5.v8.dt.metadata.mdclass.Recalculation;
import com._1c.g5.v8.dt.metadata.mdclass.Resource;
import com._1c.g5.v8.dt.metadata.mdclass.Role;
import com._1c.g5.v8.dt.metadata.mdclass.Subsystem;
import com._1c.g5.v8.dt.metadata.mdclass.Table;
import com._1c.g5.v8.dt.metadata.mdclass.TabularSectionAttribute;
import com._1c.g5.v8.dt.metadata.mdclass.Task;
import com._1c.g5.v8.dt.metadata.mdclass.URLTemplate;
import com._1c.g5.v8.dt.metadata.mdclass.WebService;
import com._1c.g5.v8.dt.rights.IRightInfosService;
import com._1c.g5.v8.dt.rights.model.ObjectRight;
import com._1c.g5.v8.dt.rights.model.ObjectRights;
import com._1c.g5.v8.dt.rights.model.Right;
import com._1c.g5.v8.dt.rights.model.RightValue;
import com._1c.g5.v8.dt.rights.model.RightsFactory;
import com._1c.g5.v8.dt.rights.model.RoleDescription;
import com._1c.g5.v8.dt.rights.model.util.RightsModelUtil;
import com.codepilot1c.core.edt.metadata.EdtMetadataGateway;
import com.codepilot1c.core.edt.metadata.EdtMetadataService;
import com.codepilot1c.core.edt.metadata.MetadataOperationCode;
import com.codepilot1c.core.edt.metadata.MetadataOperationException;
import com.codepilot1c.core.edt.rights.EdtRoleRightsService.MutateResult;
import com.codepilot1c.core.edt.rights.EdtRoleRightsService.ObjectRightsView;
import com.codepilot1c.core.edt.rights.EdtRoleRightsService.RightView;
import com.codepilot1c.core.edt.rights.EdtRoleRightsService.RoleRightsSnapshot;
import com.codepilot1c.core.tools.metadata.InspectRoleRightsTool;
import com.codepilot1c.core.tools.metadata.MutateRoleRightsTool;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class EdtRoleRightsServiceTest {

    // ---------------------------------------------------------------------------------------------
    // Existing contract tests
    // ---------------------------------------------------------------------------------------------

    @Test
    public void unsupportedExtensionConfigurationRightHasDedicatedCodeAndContext() {
        EdtRoleRightsService service = new EdtRoleRightsService();
        Configuration configuration = MdClassFactory.eINSTANCE.createConfiguration();
        configuration.setNamePrefix("ар_"); //$NON-NLS-1$

        MetadataOperationException exception = service.unsupportedRightException(
                "ДО.Артель", //$NON-NLS-1$
                "Role.ар_ОсновнаяРоль", //$NON-NLS-1$
                configuration,
                "Administration", //$NON-NLS-1$
                Set.<Right>of());

        assertEquals(MetadataOperationCode.UNSUPPORTED_IN_EXTENSION, exception.getCode());
        assertTrue(exception.getMessage().contains("\"error\":\"UNSUPPORTED_IN_EXTENSION\"")); //$NON-NLS-1$
        assertTrue(exception.getMessage().contains("\"project\":\"ДО.Артель\"")); //$NON-NLS-1$
        assertTrue(exception.getMessage().contains("\"role\":\"Role.ар_ОсновнаяРоль\"")); //$NON-NLS-1$
        assertTrue(exception.getMessage().contains("\"right\":\"Administration\"")); //$NON-NLS-1$
        assertTrue(exception.getMessage().contains("\"targetKind\":\"Configuration\"")); //$NON-NLS-1$
        assertTrue(exception.getMessage().contains("\"isExtensionProject\":true")); //$NON-NLS-1$
        assertTrue(exception.getMessage().contains("ThinClient")); //$NON-NLS-1$
    }

    @Test
    public void jsonEscapingHandlesControlCharacters() {
        String escaped = EdtRoleRightsService.escapeJson("Role.A\nB\r\"C"); //$NON-NLS-1$

        assertEquals("Role.A\\nB\\r\\\"C", escaped); //$NON-NLS-1$
    }

    @Test
    public void fallbackExtensionConfigRightsAreNotEmpty() {
        assertTrue(EdtRoleRightsService.fallbackExtensionConfigRights()
                .containsAll(List.of("ThinClient", "WebClient"))); //$NON-NLS-1$ //$NON-NLS-2$
    }

    // ---------------------------------------------------------------------------------------------
    // Real-world wms_lite scenario: set Edit=false on Catalog attribute with setForAttributesByDefault=true
    // ---------------------------------------------------------------------------------------------

    @Test
    public void wmsLiteScenarioSetsAttributeEditFalseAndLeavesViewUntouchedAndSupportsRussianFqn() {
        TestHarness harness = new TestHarness("wms_lite"); //$NON-NLS-1$
        Role role = harness.addRole("ЧтениеНСИМобильногоКладовщика", false, true, false); //$NON-NLS-1$
        Catalog nomenklatura = harness.addCatalog("Номенклатура"); //$NON-NLS-1$
        CatalogAttribute markAttr = harness.addCatalogAttribute(nomenklatura, "МаркируемыйТовар"); //$NON-NLS-1$
        CatalogAttribute otherAttr = harness.addCatalogAttribute(nomenklatura, "Артикул"); //$NON-NLS-1$

        // Parent catalog has Edit=true (and deps Update, View, Read)
        MutateResult parentRes = harness.service.mutateRoleRights("wms_lite", "ЧтениеНСИМобильногоКладовщика", //$NON-NLS-1$ //$NON-NLS-2$
                List.of(Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура", "right", "Edit", "value", true))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
        assertTrue(parentRes.operationsApplied() >= 1);

        // Set Edit=false on attribute using EN FQN
        MutateResult attrRes = harness.service.mutateRoleRights("wms_lite", "Role.ЧтениеНСИМобильногоКладовщика", //$NON-NLS-1$ //$NON-NLS-2$
                List.of(Map.of("op", "set_right", //$NON-NLS-1$ //$NON-NLS-2$
                        "object_fqn", "Catalog.Номенклатура.Attribute.МаркируемыйТовар", //$NON-NLS-1$ //$NON-NLS-2$
                        "right", "Edit", "value", false))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(1, attrRes.operationsApplied());
        assertTrue(attrRes.details().get(0).contains("Catalog.Номенклатура.Attribute.МаркируемыйТовар")); //$NON-NLS-1$
        assertTrue(attrRes.details().get(0).contains("Edit=" + RightValue.UNSET.getName())); //$NON-NLS-1$

        RoleDescription desc = (RoleDescription) role.getRights();
        ObjectRights attrRights = findObjectRightsByIdentity(desc, markAttr);
        assertNotNull("Expected ObjectRights entry on CatalogAttribute МаркируемыйТовар", attrRights); //$NON-NLS-1$
        assertEquals(1, attrRights.getRights().size());
        assertEquals("Edit", attrRights.getRights().get(0).getRight().getName()); //$NON-NLS-1$
        assertEquals(RightValue.UNSET, attrRights.getRights().get(0).getValue());

        // Set Редактирование=unset on second attribute using Russian FQN
        MutateResult ruRes = harness.service.mutateRoleRights("wms_lite", "ЧтениеНСИМобильногоКладовщика", //$NON-NLS-1$ //$NON-NLS-2$
                List.of(Map.of("op", "set_right", //$NON-NLS-1$ //$NON-NLS-2$
                        "object_fqn", "Справочник.Номенклатура.Реквизит.Артикул", //$NON-NLS-1$ //$NON-NLS-2$
                        "right", "Редактирование", "value", "unset"))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
        assertEquals(1, ruRes.operationsApplied());
        assertTrue(ruRes.details().get(0).contains("Catalog.Номенклатура.Attribute.Артикул")); //$NON-NLS-1$
        ObjectRights otherRights = findObjectRightsByIdentity(desc, otherAttr);
        assertNotNull(otherRights);
        assertEquals(RightValue.UNSET, otherRights.getRights().get(0).getValue());

        // Unchecking View on attribute MUST also uncheck Edit (View -> Edit uncheck dependency)
        MutateResult viewUnsetRes = harness.service.mutateRoleRights("wms_lite", "ЧтениеНСИМобильногоКладовщика", //$NON-NLS-1$ //$NON-NLS-2$
                List.of(Map.of("op", "set_right", //$NON-NLS-1$ //$NON-NLS-2$
                        "object_fqn", "Catalog.Номенклатура.Attribute.МаркируемыйТовар", //$NON-NLS-1$ //$NON-NLS-2$
                        "right", "View", "value", false))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(2, viewUnsetRes.operationsApplied());
        assertEquals(2, attrRights.getRights().size());

        // Setting View and Edit back to default (SET when setForAttributesByDefault=true) MUST remove empty ObjectRights
        harness.service.mutateRoleRights("wms_lite", "ЧтениеНСИМобильногоКладовщика", //$NON-NLS-1$ //$NON-NLS-2$
                List.of(Map.of("op", "set_right", //$NON-NLS-1$ //$NON-NLS-2$
                        "object_fqn", "Catalog.Номенклатура.Attribute.МаркируемыйТовар", //$NON-NLS-1$ //$NON-NLS-2$
                        "right", "Edit", "value", true))); // Edit check-dep also sets View=SET! //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertNull("Empty ObjectRights should be removed after reverting rights to default", //$NON-NLS-1$
                findObjectRightsByIdentity(desc, markAttr));

        // Verify transaction.toTransactionObject was NEVER called on contained children
        assertTrue("toTransactionObject must not be called on contained children", //$NON-NLS-1$
                harness.containedToTxCalls.isEmpty());
    }

    // ---------------------------------------------------------------------------------------------
    // TabularSection, TabularSection.Attribute, and StandardAttribute (Catalog & TabularSection)
    // ---------------------------------------------------------------------------------------------

    @Test
    public void tabularSectionAndTabularSectionAttributesAndStandardAttributesWorkEndToEnd() {
        TestHarness harness = new TestHarness("TestProj"); //$NON-NLS-1$
        Role role = harness.addRole("Кладовщик", false, true, false); //$NON-NLS-1$
        Catalog cat = harness.addCatalog("Номенклатура"); //$NON-NLS-1$
        Field codeField = harness.addStandardField(cat, "Code", "Код"); //$NON-NLS-1$ //$NON-NLS-2$
        Field descField = harness.addStandardField(cat, "Description", "Наименование"); //$NON-NLS-1$ //$NON-NLS-2$
        // Also add a DerivedField with same name as custom attribute to ensure StandardAttribute ignores DerivedField
        CatalogAttribute customCode = harness.addCatalogAttribute(cat, "Code"); //$NON-NLS-1$
        DerivedField derivedCustom = McoreFactory.eINSTANCE.createDerivedField();
        derivedCustom.setName("Code"); //$NON-NLS-1$
        derivedCustom.setSource(customCode);
        cat.getFields().add(0, derivedCustom);

        CatalogTabularSection ts = harness.addCatalogTabularSection(cat, "Упаковки"); //$NON-NLS-1$
        TabularSectionAttribute tsCol = harness.addTabularSectionAttribute(ts, "Коэффициент"); //$NON-NLS-1$
        Field tsLineNo = harness.addStandardField(ts, "LineNumber", "НомерСтроки"); //$NON-NLS-1$ //$NON-NLS-2$

        harness.service.mutateRoleRights("TestProj", "Кладовщик", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.TabularSection.Упаковки", "right", "Edit", "value", false), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Справочник.Номенклатура.ТабличнаяЧасть.Упаковки.Реквизит.Коэффициент", "right", "Edit", "value", false), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.StandardAttribute.Code", "right", "Edit", "value", false), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Справочник.Номенклатура.СтандартныйРеквизит.Наименование", "right", "Edit", "value", false), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.TabularSection.Упаковки.StandardAttribute.НомерСтроки", "right", "Edit", "value", false) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
        ));

        RoleDescription desc = (RoleDescription) role.getRights();
        assertNotNull(findObjectRightsByIdentity(desc, ts));
        assertNotNull(findObjectRightsByIdentity(desc, tsCol));
        assertNotNull("StandardAttribute.Code must resolve to non-Derived mcore.Field", findObjectRightsByIdentity(desc, codeField)); //$NON-NLS-1$
        assertNull("StandardAttribute.Code must NOT match DerivedField", findObjectRightsByIdentity(desc, derivedCustom)); //$NON-NLS-1$
        assertNotNull(findObjectRightsByIdentity(desc, descField));
        assertNotNull(findObjectRightsByIdentity(desc, tsLineNo));

        // Inspect must return exact canonical FQNs for every single subobject
        RoleRightsSnapshot full = harness.service.inspectRoleRights("TestProj", "Кладовщик", null); //$NON-NLS-1$ //$NON-NLS-2$
        List<String> fqns = full.objects().stream().map(ObjectRightsView::objectFqn).toList();
        assertTrue(fqns.contains("Catalog.Номенклатура.TabularSection.Упаковки")); //$NON-NLS-1$
        assertTrue(fqns.contains("Catalog.Номенклатура.TabularSection.Упаковки.Attribute.Коэффициент")); //$NON-NLS-1$
        assertTrue(fqns.contains("Catalog.Номенклатура.StandardAttribute.Code")); //$NON-NLS-1$
        assertTrue(fqns.contains("Catalog.Номенклатура.StandardAttribute.Description")); //$NON-NLS-1$
        assertTrue(fqns.contains("Catalog.Номенклатура.TabularSection.Упаковки.StandardAttribute.LineNumber")); //$NON-NLS-1$

        // object_filter must match subobject FQNs
        RoleRightsSnapshot stdOnly = harness.service.inspectRoleRights("TestProj", "Кладовщик", "StandardAttribute."); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(3, stdOnly.objects().size());
        assertTrue(stdOnly.objects().stream().allMatch(o -> o.objectFqn().contains("StandardAttribute."))); //$NON-NLS-1$

        RoleRightsSnapshot tsAttrOnly = harness.service.inspectRoleRights("TestProj", "Кладовщик", "Коэффициент"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(1, tsAttrOnly.objects().size());
        assertEquals("Catalog.Номенклатура.TabularSection.Упаковки.Attribute.Коэффициент", tsAttrOnly.objects().get(0).objectFqn()); //$NON-NLS-1$
        assertEquals(List.of(new RightView("Edit", "Редактирование", RightValue.UNSET.getName(), false)), tsAttrOnly.objects().get(0).rights()); //$NON-NLS-1$ //$NON-NLS-2$
    }

    // ---------------------------------------------------------------------------------------------
    // Registers (Dimension/Resource), Commands, Nested Subsystems, ExternalDataSource, HTTP/Web/CoA/Task/CalcReg
    // ---------------------------------------------------------------------------------------------

    @Test
    public void registersCommandsSubsystemsExternalDataSourceAndOtherNestedSubobjectsWork() {
        TestHarness harness = new TestHarness("FullProj"); //$NON-NLS-1$
        Role role = harness.addRole("Аналитик", false, false, false); //$NON-NLS-1$

        // InformationRegister Dimension + Resource
        InformationRegister reg = MdClassFactory.eINSTANCE.createInformationRegister();
        reg.setName("Штрихкоды"); //$NON-NLS-1$
        InformationRegisterDimension dim = MdClassFactory.eINSTANCE.createInformationRegisterDimension();
        dim.setName("Номенклатура"); //$NON-NLS-1$
        reg.getDimensions().add(dim);
        InformationRegisterResource res = MdClassFactory.eINSTANCE.createInformationRegisterResource();
        res.setName("Штрихкод"); //$NON-NLS-1$
        reg.getResources().add(res);
        harness.configuration.getInformationRegisters().add(reg);

        // Document Command
        Document doc = MdClassFactory.eINSTANCE.createDocument();
        doc.setName("Приемка"); //$NON-NLS-1$
        DocumentCommand cmd = MdClassFactory.eINSTANCE.createDocumentCommand();
        cmd.setName("ПечатьЭтикеток"); //$NON-NLS-1$
        doc.getCommands().add(cmd);
        harness.configuration.getDocuments().add(doc);

        // Nested Subsystems (3 levels)
        Subsystem subRoot = MdClassFactory.eINSTANCE.createSubsystem();
        subRoot.setName("Склад"); //$NON-NLS-1$
        Subsystem subMid = MdClassFactory.eINSTANCE.createSubsystem();
        subMid.setName("НСИ"); //$NON-NLS-1$
        subMid.setParentSubsystem(subRoot);
        subRoot.getSubsystems().add(subMid);
        Subsystem subLeaf = MdClassFactory.eINSTANCE.createSubsystem();
        subLeaf.setName("Справочники"); //$NON-NLS-1$
        subLeaf.setParentSubsystem(subMid);
        subMid.getSubsystems().add(subLeaf);
        harness.configuration.getSubsystems().add(subRoot);

        // ExternalDataSource -> Table -> Field, Cube -> DimensionTable -> Field, Cube -> Dimension/Resource, Function
        ExternalDataSource eds = MdClassFactory.eINSTANCE.createExternalDataSource();
        eds.setName("ВнешняяБД"); //$NON-NLS-1$
        Table table = MdClassFactory.eINSTANCE.createTable();
        table.setName("Остатки"); //$NON-NLS-1$
        table.setParentDataSource(eds);
        com._1c.g5.v8.dt.metadata.mdclass.Field tableField = MdClassFactory.eINSTANCE.createField();
        tableField.setName("Количество"); //$NON-NLS-1$
        table.getTableFields().add(tableField);
        eds.getTables().add(table);

        Cube cube = MdClassFactory.eINSTANCE.createCube();
        cube.setName("Продажи"); //$NON-NLS-1$
        cube.setParentDataSource(eds);
        Dimension cubeDim = MdClassFactory.eINSTANCE.createDimension();
        cubeDim.setName("Регион"); //$NON-NLS-1$
        cube.getDimensions().add(cubeDim);
        Resource cubeRes = MdClassFactory.eINSTANCE.createResource();
        cubeRes.setName("Сумма"); //$NON-NLS-1$
        cube.getResources().add(cubeRes);
        DimensionTable dimTable = MdClassFactory.eINSTANCE.createDimensionTable();
        dimTable.setName("Регионы"); //$NON-NLS-1$
        dimTable.setParentCube(cube);
        com._1c.g5.v8.dt.metadata.mdclass.Field dtField = MdClassFactory.eINSTANCE.createField();
        dtField.setName("КодРегиона"); //$NON-NLS-1$
        dimTable.getFields().add(dtField);
        cube.getDimensionTables().add(dimTable);
        eds.getCubes().add(cube);

        Function edsFunc = MdClassFactory.eINSTANCE.createFunction();
        edsFunc.setName("ПолучитьОстаток"); //$NON-NLS-1$
        eds.getFunctions().add(edsFunc);
        harness.configuration.getExternalDataSources().add(eds);

        // HTTPService -> URLTemplate -> Method
        HTTPService http = MdClassFactory.eINSTANCE.createHTTPService();
        http.setName("ApiV1"); //$NON-NLS-1$
        URLTemplate tpl = MdClassFactory.eINSTANCE.createURLTemplate();
        tpl.setName("Items"); //$NON-NLS-1$
        Method method = MdClassFactory.eINSTANCE.createMethod();
        method.setName("Get"); //$NON-NLS-1$
        tpl.getMethods().add(method);
        http.getUrlTemplates().add(tpl);
        harness.configuration.getHttpServices().add(http);

        // WebService -> Operation
        WebService ws = MdClassFactory.eINSTANCE.createWebService();
        ws.setName("ExchangeWS"); //$NON-NLS-1$
        Operation op = MdClassFactory.eINSTANCE.createOperation();
        op.setName("Ping"); //$NON-NLS-1$
        ws.getOperations().add(op);
        harness.configuration.getWebServices().add(ws);

        // ChartOfAccounts -> AccountingFlag, ExtDimensionAccountingFlag, StandardTabularSection -> StandardAttribute
        ChartOfAccounts coa = MdClassFactory.eINSTANCE.createChartOfAccounts();
        coa.setName("Хозрасчетный"); //$NON-NLS-1$
        AccountingFlag af = MdClassFactory.eINSTANCE.createAccountingFlag();
        af.setName("Количественный"); //$NON-NLS-1$
        coa.getAccountingFlags().add(af);
        ExtDimensionAccountingFlag edaf = MdClassFactory.eINSTANCE.createExtDimensionAccountingFlag();
        edaf.setName("Валютный"); //$NON-NLS-1$
        coa.getExtDimensionAccountingFlags().add(edaf);
        StandardTabularPart extDims = McoreFactory.eINSTANCE.createStandardTabularPart();
        extDims.setName("ExtDimensionTypes"); //$NON-NLS-1$
        extDims.setNameRu("ВидыСубконто"); //$NON-NLS-1$
        Field extDimType = harness.addStandardField(extDims, "ExtDimensionType", "ВидСубконто"); //$NON-NLS-1$ //$NON-NLS-2$
        coa.getTabularParts().add(extDims);
        harness.configuration.getChartsOfAccounts().add(coa);

        // Task -> AddressingAttribute, CalculationRegister -> Recalculation, IntegrationService -> Channel
        Task task = MdClassFactory.eINSTANCE.createTask();
        task.setName("ЗадачаИсполнителя"); //$NON-NLS-1$
        AddressingAttribute addrAttr = MdClassFactory.eINSTANCE.createAddressingAttribute();
        addrAttr.setName("Исполнитель"); //$NON-NLS-1$
        task.getAddressingAttributes().add(addrAttr);
        harness.configuration.getTasks().add(task);

        CalculationRegister calcReg = MdClassFactory.eINSTANCE.createCalculationRegister();
        calcReg.setName("Начисления"); //$NON-NLS-1$
        Recalculation recalc = MdClassFactory.eINSTANCE.createRecalculation();
        recalc.setName("ПерерасчетОклада"); //$NON-NLS-1$
        calcReg.getRecalculations().add(recalc);
        harness.configuration.getCalculationRegisters().add(calcReg);

        IntegrationService is = MdClassFactory.eINSTANCE.createIntegrationService();
        is.setName("Шина"); //$NON-NLS-1$
        IntegrationServiceChannel ch = MdClassFactory.eINSTANCE.createIntegrationServiceChannel();
        ch.setName("Входящие"); //$NON-NLS-1$
        is.getIntegrationServiceChannels().add(ch);
        harness.configuration.getIntegrationServices().add(is);

        harness.service.mutateRoleRights("FullProj", "Аналитик", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                Map.of("op", "set_right", "object_fqn", "InformationRegister.Штрихкоды.Dimension.Номенклатура", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "РегистрСведений.Штрихкоды.Ресурс.Штрихкод", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Document.Приемка.Command.ПечатьЭтикеток", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Subsystem.Склад.Subsystem.НСИ.Subsystem.Справочники", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ExternalDataSource.ВнешняяБД.Table.Остатки", "right", "Read", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ВнешнийИсточникДанных.ВнешняяБД.Таблица.Остатки.Поле.Количество", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ExternalDataSource.ВнешняяБД.Cube.Продажи.DimensionTable.Регионы.Field.КодРегиона", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ExternalDataSource.ВнешняяБД.Cube.Продажи.Dimension.Регион", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ExternalDataSource.ВнешняяБД.Cube.Продажи.Resource.Сумма", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ExternalDataSource.ВнешняяБД.Function.ПолучитьОстаток", "right", "Use", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "HTTPService.ApiV1.URLTemplate.Items.Method.Get", "right", "Use", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "WebService.ExchangeWS.Operation.Ping", "right", "Use", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ChartOfAccounts.Хозрасчетный.AccountingFlag.Количественный", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ChartOfAccounts.Хозрасчетный.ExtDimensionAccountingFlag.Валютный", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "ChartOfAccounts.Хозрасчетный.StandardTabularSection.ВидыСубконто.StandardAttribute.ВидСубконто", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Task.ЗадачаИсполнителя.AddressingAttribute.Исполнитель", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "CalculationRegister.Начисления.Recalculation.ПерерасчетОклада", "right", "Read", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "IntegrationService.Шина.IntegrationServiceChannel.Входящие", "right", "Use", "value", true) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
        ));

        RoleDescription desc = (RoleDescription) role.getRights();
        assertNotNull(findObjectRightsByIdentity(desc, dim));
        assertNotNull(findObjectRightsByIdentity(desc, res));
        assertNotNull(findObjectRightsByIdentity(desc, cmd));
        assertNotNull(findObjectRightsByIdentity(desc, subLeaf));
        assertNotNull(findObjectRightsByIdentity(desc, table));
        assertNotNull(findObjectRightsByIdentity(desc, tableField));
        assertNotNull(findObjectRightsByIdentity(desc, dtField));
        assertNotNull(findObjectRightsByIdentity(desc, cubeDim));
        assertNotNull(findObjectRightsByIdentity(desc, cubeRes));
        assertNotNull(findObjectRightsByIdentity(desc, edsFunc));
        assertNotNull(findObjectRightsByIdentity(desc, method));
        assertNotNull(findObjectRightsByIdentity(desc, op));
        assertNotNull(findObjectRightsByIdentity(desc, af));
        assertNotNull(findObjectRightsByIdentity(desc, edaf));
        assertNotNull(findObjectRightsByIdentity(desc, extDimType));
        assertNotNull(findObjectRightsByIdentity(desc, addrAttr));
        assertNotNull(findObjectRightsByIdentity(desc, recalc));
        assertNotNull(findObjectRightsByIdentity(desc, ch));

        RoleRightsSnapshot snapshot = harness.service.inspectRoleRights("FullProj", "Аналитик", null); //$NON-NLS-1$ //$NON-NLS-2$
        List<String> fqns = snapshot.objects().stream().map(ObjectRightsView::objectFqn).toList();
        assertTrue(fqns.contains("InformationRegister.Штрихкоды.Dimension.Номенклатура")); //$NON-NLS-1$
        assertTrue(fqns.contains("InformationRegister.Штрихкоды.Resource.Штрихкод")); //$NON-NLS-1$
        assertTrue(fqns.contains("Document.Приемка.Command.ПечатьЭтикеток")); //$NON-NLS-1$
        assertTrue(fqns.contains("Subsystem.Склад.Subsystem.НСИ.Subsystem.Справочники")); //$NON-NLS-1$
        assertTrue(fqns.contains("ExternalDataSource.ВнешняяБД.Table.Остатки")); //$NON-NLS-1$
        assertTrue(fqns.contains("ExternalDataSource.ВнешняяБД.Table.Остатки.Field.Количество")); //$NON-NLS-1$
        assertTrue(fqns.contains("ExternalDataSource.ВнешняяБД.Cube.Продажи.DimensionTable.Регионы.Field.КодРегиона")); //$NON-NLS-1$
        assertTrue(fqns.contains("ExternalDataSource.ВнешняяБД.Cube.Продажи.Dimension.Регион")); //$NON-NLS-1$
        assertTrue(fqns.contains("ExternalDataSource.ВнешняяБД.Cube.Продажи.Resource.Сумма")); //$NON-NLS-1$
        assertTrue(fqns.contains("ExternalDataSource.ВнешняяБД.Function.ПолучитьОстаток")); //$NON-NLS-1$
        assertTrue(fqns.contains("HTTPService.ApiV1.URLTemplate.Items.Method.Get")); //$NON-NLS-1$
        assertTrue(fqns.contains("WebService.ExchangeWS.Operation.Ping")); //$NON-NLS-1$
        assertTrue(fqns.contains("ChartOfAccounts.Хозрасчетный.AccountingFlag.Количественный")); //$NON-NLS-1$
        assertTrue(fqns.contains("ChartOfAccounts.Хозрасчетный.ExtDimensionAccountingFlag.Валютный")); //$NON-NLS-1$
        assertTrue(fqns.contains("ChartOfAccounts.Хозрасчетный.StandardTabularSection.ExtDimensionTypes.StandardAttribute.ExtDimensionType")); //$NON-NLS-1$
        assertTrue(fqns.contains("Task.ЗадачаИсполнителя.AddressingAttribute.Исполнитель")); //$NON-NLS-1$
        assertTrue(fqns.contains("CalculationRegister.Начисления.Recalculation.ПерерасчетОклада")); //$NON-NLS-1$
        assertTrue(fqns.contains("IntegrationService.Шина.IntegrationServiceChannel.Входящие")); //$NON-NLS-1$

        // Non-containment nested BM top objects MUST be passed through toTransactionObject; contained children MUST NOT
        assertTrue(harness.topToTxCalls.contains(subLeaf));
        assertTrue(harness.topToTxCalls.contains(table));
        assertTrue(harness.topToTxCalls.contains(dimTable));
        assertTrue(harness.containedToTxCalls.isEmpty());
    }

    // ---------------------------------------------------------------------------------------------
    // clear_object on subobject leaves parent intact
    // ---------------------------------------------------------------------------------------------

    @Test
    public void clearObjectOnSubobjectRemovesOnlySubobjectAndPreservesParentRights() {
        TestHarness harness = new TestHarness("ClearProj"); //$NON-NLS-1$
        Role role = harness.addRole("Оператор", false, true, false); //$NON-NLS-1$
        Catalog cat = harness.addCatalog("Номенклатура"); //$NON-NLS-1$
        CatalogAttribute attr = harness.addCatalogAttribute(cat, "МаркируемыйТовар"); //$NON-NLS-1$

        harness.service.mutateRoleRights("ClearProj", "Оператор", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура", "right", "Read", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.Attribute.МаркируемыйТовар", "right", "Edit", "value", false) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
        ));

        RoleDescription desc = (RoleDescription) role.getRights();
        assertNotNull(findObjectRightsByIdentity(desc, cat));
        assertNotNull(findObjectRightsByIdentity(desc, attr));

        MutateResult clearRes = harness.service.mutateRoleRights("ClearProj", "Оператор", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                Map.of("op", "clear_object", "object_fqn", "Справочник.Номенклатура.Реквизит.МаркируемыйТовар") //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
        ));
        assertEquals(1, clearRes.operationsApplied());
        assertEquals(List.of("clear Catalog.Номенклатура.Attribute.МаркируемыйТовар"), clearRes.details()); //$NON-NLS-1$

        assertNull("Cleared attribute ObjectRights must be removed", findObjectRightsByIdentity(desc, attr)); //$NON-NLS-1$
        assertNotNull("Parent Catalog ObjectRights must remain intact", findObjectRightsByIdentity(desc, cat)); //$NON-NLS-1$
    }

    @Test
    public void toolSchemasAreValidJsonAndDocumentNestedSubobjectSupport() {
        JsonObject mutateSchema = JsonParser.parseString(new MutateRoleRightsTool().getParameterSchema())
                .getAsJsonObject();
        String objectFqnDesc = mutateSchema
                .getAsJsonObject("properties") //$NON-NLS-1$
                .getAsJsonObject("operations") //$NON-NLS-1$
                .getAsJsonObject("items") //$NON-NLS-1$
                .getAsJsonObject("properties") //$NON-NLS-1$
                .getAsJsonObject("object_fqn") //$NON-NLS-1$
                .get("description") //$NON-NLS-1$
                .getAsString();
        assertTrue(objectFqnDesc.contains("Attribute")); //$NON-NLS-1$
        assertTrue(objectFqnDesc.contains("StandardAttribute")); //$NON-NLS-1$
        assertTrue(objectFqnDesc.contains("TabularSection")); //$NON-NLS-1$

        JsonObject inspectSchema = JsonParser.parseString(new InspectRoleRightsTool().getParameterSchema())
                .getAsJsonObject();
        String filterDesc = inspectSchema
                .getAsJsonObject("properties") //$NON-NLS-1$
                .getAsJsonObject("object_filter") //$NON-NLS-1$
                .get("description") //$NON-NLS-1$
                .getAsString();
        assertTrue(filterDesc.contains("StandardAttribute")); //$NON-NLS-1$
    }

    @Test
    public void configurationTargetAndInspectWorkCleanly() {
        TestHarness harness = new TestHarness("CfgProj"); //$NON-NLS-1$
        Role role = harness.addRole("Админ", false, false, false); //$NON-NLS-1$

        harness.service.mutateRoleRights("CfgProj", "Админ", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                Map.of("op", "set_config_right", "right", "ThinClient", "value", true) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
        ));

        RoleRightsSnapshot snapshot = harness.service.inspectRoleRights("CfgProj", "Админ", "Configuration"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(1, snapshot.objects().size());
        assertEquals("Configuration", snapshot.objects().get(0).objectFqn()); //$NON-NLS-1$

        harness.service.mutateRoleRights("CfgProj", "Админ", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                Map.of("op", "clear_object", "object_fqn", "Configuration") //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
        ));
        assertTrue(((RoleDescription) role.getRights()).getRights().isEmpty());
    }

    // ---------------------------------------------------------------------------------------------
    // Verifier findings: live-EDT proxy resolution, BM FQN fallback, inspect proxy formatting, case-insensitivity
    // ---------------------------------------------------------------------------------------------

    @Test
    public void unresolvedProxiesInNonContainmentCollectionsResolveViaUriAndBmFqnFallback() {
        TestHarness harness = new TestHarness("ProxyProj"); //$NON-NLS-1$
        Role role = harness.addRole("РольПрокси", false, false, false); //$NON-NLS-1$

        // 1) ExternalDataSource.tables contains an unresolved EMF proxy resolved via transaction.getObjectByUri
        ExternalDataSource eds = MdClassFactory.eINSTANCE.createExternalDataSource();
        eds.setName("ВнешняяБД"); //$NON-NLS-1$
        Table realTable = MdClassFactory.eINSTANCE.createTable();
        realTable.setName("Остатки"); //$NON-NLS-1$
        realTable.setParentDataSource(eds);
        com._1c.g5.v8.dt.metadata.mdclass.Field realField = MdClassFactory.eINSTANCE.createField();
        realField.setName("Количество"); //$NON-NLS-1$
        realTable.getTableFields().add(realField);

        URI tableProxyUri = BmUriUtil.createTopBmObjectUri("ProxyProj", "ExternalDataSource.ВнешняяБД.Table.Остатки"); //$NON-NLS-1$ //$NON-NLS-2$
        Table tableProxy = MdClassFactory.eINSTANCE.createTable();
        ((InternalEObject) tableProxy).eSetProxyURI(tableProxyUri);
        assertTrue(tableProxy.eIsProxy());
        assertNull(tableProxy.getName());
        eds.getTables().add(tableProxy);
        harness.configuration.getExternalDataSources().add(eds);
        harness.objectsByUri.put(tableProxyUri, (IBmObject) realTable);

        // 2) Nested Subsystem is an unresolvable proxy in collection; resolved via BM getTopObjectByFqn / ignore-case
        Subsystem rootSub = MdClassFactory.eINSTANCE.createSubsystem();
        rootSub.setName("Склад"); //$NON-NLS-1$
        Subsystem childProxy = MdClassFactory.eINSTANCE.createSubsystem();
        ((InternalEObject) childProxy).eSetProxyURI(
                BmUriUtil.createTopBmObjectUri("ProxyProj", "Subsystem.Склад.Subsystem.Вложенная")); //$NON-NLS-1$ //$NON-NLS-2$
        rootSub.getSubsystems().add(childProxy);
        harness.configuration.getSubsystems().add(rootSub);

        Subsystem realNestedSub = MdClassFactory.eINSTANCE.createSubsystem();
        realNestedSub.setName("Вложенная"); //$NON-NLS-1$
        realNestedSub.setParentSubsystem(rootSub);
        harness.topObjectsByFqn.put("Subsystem.Склад.Subsystem.Вложенная", (IBmObject) realNestedSub); //$NON-NLS-1$

        // 3) Case-insensitive match in findMdObjectByName + null toTransactionObject(role) guard
        Catalog cat = harness.addCatalog("Номенклатура"); //$NON-NLS-1$
        CatalogAttribute attr = harness.addCatalogAttribute(cat, "МаркируемыйТовар"); //$NON-NLS-1$
        harness.returnNullForRoleToTx = true;

        MutateResult res = harness.service.mutateRoleRights("ProxyProj", "РольПрокси", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                Map.of("op", "set_right", "object_fqn", "ExternalDataSource.ВнешняяБД.Table.Остатки.Field.Количество", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "Subsystem.Склад.Subsystem.вложенная", "right", "View", "value", true), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                Map.of("op", "set_right", "object_fqn", "catalog.номенклатура.attribute.маркируемыйтовар", "right", "View", "value", true) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
        ));
        assertEquals(3, res.operationsApplied());
        assertTrue(res.details().get(0).contains("ExternalDataSource.ВнешняяБД.Table.Остатки.Field.Количество")); //$NON-NLS-1$
        assertTrue(res.details().get(1).contains("Subsystem.Склад.Subsystem.Вложенная")); //$NON-NLS-1$
        assertTrue(res.details().get(2).contains("Catalog.Номенклатура.Attribute.МаркируемыйТовар")); //$NON-NLS-1$

        RoleDescription desc = (RoleDescription) role.getRights();
        assertNotNull(findObjectRightsByIdentity(desc, realField));
        assertNotNull(findObjectRightsByIdentity(desc, realNestedSub));
        assertNotNull(findObjectRightsByIdentity(desc, attr));
        assertTrue(harness.containedToTxCalls.isEmpty());
    }

    @Test
    public void inspectRoleRightsFormatsUnresolvedEmfProxiesUsingBmUriAndFragmentFallbacks() {
        TestHarness harness = new TestHarness("InspectProxyProj"); //$NON-NLS-1$
        Role role = harness.addRole("ПроксиЧтение", false, false, false); //$NON-NLS-1$
        RoleDescription desc = (RoleDescription) role.getRights();
        Right rView = right("View", "Просмотр"); //$NON-NLS-1$ //$NON-NLS-2$

        // Top BM proxy
        Catalog catProxy = MdClassFactory.eINSTANCE.createCatalog();
        ((InternalEObject) catProxy).eSetProxyURI(
                BmUriUtil.createTopBmObjectUri("InspectProxyProj", "Catalog.УдаленныйСправочник")); //$NON-NLS-1$ //$NON-NLS-2$
        addProxyObjectRight(desc, catProxy, rView);

        // Nested BM top proxy
        Table tableProxy = MdClassFactory.eINSTANCE.createTable();
        ((InternalEObject) tableProxy).eSetProxyURI(
                BmUriUtil.createTopBmObjectUri("InspectProxyProj", "ExternalDataSource.БД.Table.УдаленнаяТаблица")); //$NON-NLS-1$ //$NON-NLS-2$
        addProxyObjectRight(desc, tableProxy, rView);

        // Contained attribute BM proxy
        CatalogAttribute attrProxy = MdClassFactory.eINSTANCE.createCatalogAttribute();
        ((InternalEObject) attrProxy).eSetProxyURI(BmUriUtil.createContainedBmObjectUri(
                "InspectProxyProj", "Catalog.Номенклатура", //$NON-NLS-1$ //$NON-NLS-2$
                "/attributes:" + BmUriUtil.encodeCollectionItemId("УдаленныйРеквизит"))); //$NON-NLS-1$ //$NON-NLS-2$
        addProxyObjectRight(desc, attrProxy, rView);

        // Contained tabular section attribute BM proxy
        TabularSectionAttribute tsAttrProxy = MdClassFactory.eINSTANCE.createTabularSectionAttribute();
        ((InternalEObject) tsAttrProxy).eSetProxyURI(BmUriUtil.createContainedBmObjectUri(
                "InspectProxyProj", "Catalog.Номенклатура", //$NON-NLS-1$ //$NON-NLS-2$
                "/tabularSections:" + BmUriUtil.encodeCollectionItemId("Упаковки") //$NON-NLS-1$ //$NON-NLS-2$
                        + "/attributes:" + BmUriUtil.encodeCollectionItemId("Коэффициент"))); //$NON-NLS-1$ //$NON-NLS-2$
        addProxyObjectRight(desc, tsAttrProxy, rView);

        // StandardAttribute mcore.Field BM proxy
        Field stdProxy = McoreFactory.eINSTANCE.createField();
        ((InternalEObject) stdProxy).eSetProxyURI(BmUriUtil.createContainedBmObjectUri(
                "InspectProxyProj", "Catalog.Номенклатура", //$NON-NLS-1$ //$NON-NLS-2$
                "/fields:" + BmUriUtil.encodeCollectionItemId("StandardAttribute:Code"))); //$NON-NLS-1$ //$NON-NLS-2$
        addProxyObjectRight(desc, stdProxy, rView);

        // Non-BM fragment proxy
        Catalog fragProxy = MdClassFactory.eINSTANCE.createCatalog();
        ((InternalEObject) fragProxy).eSetProxyURI(URI.createURI("platform:/resource/P/x#Catalog.ФрагментПрокси")); //$NON-NLS-1$
        addProxyObjectRight(desc, fragProxy, rView);

        RoleRightsSnapshot snapshot = harness.service.inspectRoleRights("InspectProxyProj", "ПроксиЧтение", null); //$NON-NLS-1$ //$NON-NLS-2$
        List<String> fqns = snapshot.objects().stream().map(ObjectRightsView::objectFqn).toList();
        assertTrue("Expected top BM proxy FQN, got: " + fqns, fqns.contains("Catalog.УдаленныйСправочник")); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue("Expected nested BM top proxy FQN, got: " + fqns, fqns.contains("ExternalDataSource.БД.Table.УдаленнаяТаблица")); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue("Expected contained attribute BM proxy FQN, got: " + fqns, fqns.contains("Catalog.Номенклатура.Attribute.УдаленныйРеквизит")); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue("Expected TS attribute BM proxy FQN, got: " + fqns, fqns.contains("Catalog.Номенклатура.TabularSection.Упаковки.Attribute.Коэффициент")); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue("Expected StandardAttribute BM proxy FQN, got: " + fqns, fqns.contains("Catalog.Номенклатура.StandardAttribute.Code")); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue("Expected non-BM fragment proxy FQN, got: " + fqns, fqns.contains("Catalog.ФрагментПрокси")); //$NON-NLS-1$ //$NON-NLS-2$
    }

    private static void addProxyObjectRight(RoleDescription desc, EObject proxy, Right right) {
        ObjectRights or = RightsFactory.eINSTANCE.createObjectRights();
        or.setObject(proxy);
        ObjectRight entry = RightsFactory.eINSTANCE.createObjectRight();
        entry.setRight(right);
        entry.setValue(RightValue.SET);
        or.getRights().add(entry);
        desc.getRights().add(or);
    }

    // ---------------------------------------------------------------------------------------------
    // Error cases
    // ---------------------------------------------------------------------------------------------

    @Test
    public void unknownAttributeThrowsMetadataNotFound() {
        TestHarness harness = new TestHarness("ErrProj"); //$NON-NLS-1$
        harness.addRole("Роль1", false, true, false); //$NON-NLS-1$
        harness.addCatalog("Номенклатура"); //$NON-NLS-1$

        MetadataOperationException ex = assertThrowsMetadataError(() ->
                harness.service.mutateRoleRights("ErrProj", "Роль1", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.Attribute.НетТакого", "right", "Edit", "value", false) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                )));
        assertEquals(MetadataOperationCode.METADATA_NOT_FOUND, ex.getCode());
        assertTrue(ex.getMessage().contains("НетТакого")); //$NON-NLS-1$
    }

    @Test
    public void unknownTabularSectionThrowsMetadataNotFound() {
        TestHarness harness = new TestHarness("ErrProj"); //$NON-NLS-1$
        harness.addRole("Роль1", false, true, false); //$NON-NLS-1$
        harness.addCatalog("Номенклатура"); //$NON-NLS-1$

        MetadataOperationException ex = assertThrowsMetadataError(() ->
                harness.service.mutateRoleRights("ErrProj", "Роль1", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.TabularSection.НетТЧ.Attribute.Кол", "right", "Edit", "value", false) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                )));
        assertEquals(MetadataOperationCode.METADATA_NOT_FOUND, ex.getCode());
        assertTrue(ex.getMessage().contains("НетТЧ")); //$NON-NLS-1$
    }

    @Test
    public void invalidFqnFormatsThrowInvalidMetadataName() {
        TestHarness harness = new TestHarness("ErrProj"); //$NON-NLS-1$
        harness.addRole("Роль1", false, true, false); //$NON-NLS-1$
        harness.addCatalog("Номенклатура"); //$NON-NLS-1$

        // Odd number of segments
        MetadataOperationException oddEx = assertThrowsMetadataError(() ->
                harness.service.mutateRoleRights("ErrProj", "Роль1", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.Attribute", "right", "Edit", "value", false) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                )));
        assertEquals(MetadataOperationCode.INVALID_METADATA_NAME, oddEx.getCode());

        // Empty segment
        MetadataOperationException emptySegEx = assertThrowsMetadataError(() ->
                harness.service.mutateRoleRights("ErrProj", "Роль1", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        Map.of("op", "set_right", "object_fqn", "Catalog..Attribute.X", "right", "Edit", "value", false) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                )));
        assertEquals(MetadataOperationCode.INVALID_METADATA_NAME, emptySegEx.getCode());

        // Unknown subobject kind
        MetadataOperationException unknownKindEx = assertThrowsMetadataError(() ->
                harness.service.mutateRoleRights("ErrProj", "Роль1", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.BogusKind.X", "right", "Edit", "value", false) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                )));
        assertEquals(MetadataOperationCode.INVALID_METADATA_NAME, unknownKindEx.getCode());
    }

    @Test
    public void unsupportedRightOnSubobjectThrowsInvalidPropertyValueWithAvailableRights() {
        TestHarness harness = new TestHarness("ErrProj"); //$NON-NLS-1$
        harness.addRole("Роль1", false, true, false); //$NON-NLS-1$
        Catalog cat = harness.addCatalog("Номенклатура"); //$NON-NLS-1$
        harness.addCatalogAttribute(cat, "МаркируемыйТовар"); //$NON-NLS-1$

        MetadataOperationException ex = assertThrowsMetadataError(() ->
                harness.service.mutateRoleRights("ErrProj", "Роль1", List.of( //$NON-NLS-1$ //$NON-NLS-2$
                        Map.of("op", "set_right", "object_fqn", "Catalog.Номенклатура.Attribute.МаркируемыйТовар", "right", "Posting", "value", true) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
                )));
        assertEquals(MetadataOperationCode.INVALID_PROPERTY_VALUE, ex.getCode());
        assertTrue(ex.getMessage().contains("RIGHT_NOT_AVAILABLE")); //$NON-NLS-1$
        assertTrue(ex.getMessage().contains("View")); //$NON-NLS-1$
        assertTrue(ex.getMessage().contains("Edit")); //$NON-NLS-1$
    }

    @Test
    public void standardAttributeLookupWorksWithRussianAliasEvenWhenNameRuIsNotPopulated() {
        TestHarness harness = new TestHarness("AliasProj"); //$NON-NLS-1$
        harness.addRole("Роль1", false, true, false); //$NON-NLS-1$
        Catalog cat = harness.addCatalog("Номенклатура"); //$NON-NLS-1$
        Field deletionMark = McoreFactory.eINSTANCE.createField();
        deletionMark.setName("DeletionMark"); //$NON-NLS-1$
        // Deliberately leave nameRu unset to test fallback alias map
        cat.getFields().add(deletionMark);

        RoleRightsTargetResolver.ResolvedTarget resolved = RoleRightsTargetResolver.resolveTarget(
                harness.configuration, null, "Справочник.Номенклатура.СтандартныйРеквизит.ПометкаУдаления"); //$NON-NLS-1$
        assertSame(deletionMark, resolved.target());
        assertEquals("Catalog.Номенклатура.StandardAttribute.DeletionMark", resolved.canonicalFqn()); //$NON-NLS-1$
        assertFalse(RightsModelUtil.useSetRightsForAttributesAndTabularSectionsByDefault(cat));
        assertTrue(RightsModelUtil.useSetRightsForAttributesAndTabularSectionsByDefault(deletionMark));
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers & test harness
    // ---------------------------------------------------------------------------------------------

    private static MetadataOperationException assertThrowsMetadataError(Runnable action) {
        try {
            action.run();
            fail("Expected MetadataOperationException"); //$NON-NLS-1$
            return null;
        } catch (MetadataOperationException e) {
            return e;
        }
    }

    private static ObjectRights findObjectRightsByIdentity(RoleDescription description, EObject target) {
        for (ObjectRights candidate : description.getRights()) {
            if (candidate != null && candidate.getObject() == target) {
                return candidate;
            }
        }
        return null;
    }

    private static Right right(String name, String nameRu) {
        Right r = RightsFactory.eINSTANCE.createRight();
        r.setName(name);
        r.setNameRu(nameRu);
        return r;
    }

    private static final class TestHarness {
        final String projectName;
        final Configuration configuration;
        final Map<String, Role> rolesByFqn = new HashMap<>();
        final Map<URI, IBmObject> objectsByUri = new HashMap<>();
        final Map<String, IBmObject> topObjectsByFqn = new HashMap<>();
        final List<EObject> topToTxCalls = new ArrayList<>();
        final List<EObject> containedToTxCalls = new ArrayList<>();
        boolean returnNullForRoleToTx;
        final EdtRoleRightsService service;

        TestHarness(String projectName) {
            this.projectName = projectName;
            this.configuration = MdClassFactory.eINSTANCE.createConfiguration();
            this.configuration.setName("TestConfig"); //$NON-NLS-1$

            IProject project = (IProject) Proxy.newProxyInstance(
                    IProject.class.getClassLoader(),
                    new Class<?>[] {IProject.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "exists" -> Boolean.TRUE; //$NON-NLS-1$
                        case "getName" -> projectName; //$NON-NLS-1$
                        default -> null;
                    });

            IBmNamespace namespace = (IBmNamespace) Proxy.newProxyInstance(
                    IBmNamespace.class.getClassLoader(),
                    new Class<?>[] {IBmNamespace.class},
                    (proxy, method, args) -> "getName".equals(method.getName()) ? projectName : null); //$NON-NLS-1$

            IConfigurationProvider configProvider = (IConfigurationProvider) Proxy.newProxyInstance(
                    IConfigurationProvider.class.getClassLoader(),
                    new Class<?>[] {IConfigurationProvider.class},
                    (proxy, method, args) -> "getConfiguration".equals(method.getName()) ? configuration : null); //$NON-NLS-1$

            IBmTransaction readTx = (IBmTransaction) Proxy.newProxyInstance(
                    IBmTransaction.class.getClassLoader(),
                    new Class<?>[] {IBmTransaction.class},
                    (proxy, method, args) -> {
                        if ("getTopObjectByFqn".equals(method.getName()) && args != null && args.length == 1) { //$NON-NLS-1$
                            return rolesByFqn.get(args[0]);
                        }
                        return null;
                    });

            IBmModelManager modelManager = (IBmModelManager) Proxy.newProxyInstance(
                    IBmModelManager.class.getClassLoader(),
                    new Class<?>[] {IBmModelManager.class},
                    (proxy, method, args) -> {
                        if ("executeReadOnlyTask".equals(method.getName()) && args != null && args.length == 2 //$NON-NLS-1$
                                && args[1] instanceof IBmSingleNamespaceTask<?> task) {
                            return task.execute(readTx);
                        }
                        if ("getBmNamespace".equals(method.getName())) { //$NON-NLS-1$
                            return namespace;
                        }
                        return null;
                    });

            EdtMetadataGateway gateway = new EdtMetadataGateway() {
                @Override
                public IProject resolveProject(String name) {
                    return projectName.equals(name) ? project : null;
                }

                @Override
                public IConfigurationProvider getConfigurationProvider() {
                    return configProvider;
                }

                @Override
                public IBmModelManager getBmModelManager() {
                    return modelManager;
                }
            };

            IBmPlatformTransaction writeTx = (IBmPlatformTransaction) Proxy.newProxyInstance(
                    IBmPlatformTransaction.class.getClassLoader(),
                    new Class<?>[] {IBmPlatformTransaction.class},
                    (proxy, method, args) -> {
                        if ("toTransactionObject".equals(method.getName()) && args != null && args.length == 1 //$NON-NLS-1$
                                && args[0] instanceof EObject obj) {
                            if (returnNullForRoleToTx && obj instanceof Role) {
                                return null;
                            }
                            if (obj.eContainer() != null) {
                                containedToTxCalls.add(obj);
                            } else {
                                topToTxCalls.add(obj);
                            }
                            return obj;
                        }
                        if ("getObjectByUri".equals(method.getName()) && args != null && args.length == 1 //$NON-NLS-1$
                                && args[0] instanceof URI uri) {
                            return objectsByUri.get(uri);
                        }
                        if ("getTopObjectByFqn".equals(method.getName()) && args != null && args.length == 2 //$NON-NLS-1$
                                && args[1] instanceof String fqn) {
                            return topObjectsByFqn.get(fqn);
                        }
                        if ("getTopObjectsByFqnIgnoreCase".equals(method.getName()) && args != null && args.length == 2 //$NON-NLS-1$
                                && args[1] instanceof String fqn) {
                            List<IBmObject> matched = new ArrayList<>();
                            for (Map.Entry<String, IBmObject> entry : topObjectsByFqn.entrySet()) {
                                if (entry.getKey().equalsIgnoreCase(fqn)) {
                                    matched.add(entry.getValue());
                                }
                            }
                            return matched.iterator();
                        }
                        return null;
                    });

            IRightInfosService rightInfos = createRightInfosStub();

            EdtMetadataService metadataService = new EdtMetadataService(gateway) {
                @Override
                public IRightInfosService resolveRightInfosService() {
                    return rightInfos;
                }

                @Override
                public void mutateTopObjectAndExport(String pName, String topObjectFqn,
                        Consumer<IBmPlatformTransaction> mutation) {
                    mutation.accept(writeTx);
                }
            };

            this.service = new EdtRoleRightsService(gateway, metadataService);
        }

        Role addRole(String name, boolean setForNew, boolean setForAttrs, boolean independentChildren) {
            Role role = MdClassFactory.eINSTANCE.createRole();
            role.setName(name);
            RoleDescription desc = RightsFactory.eINSTANCE.createRoleDescription();
            desc.setSetForNewObjects(setForNew);
            desc.setSetForAttributesByDefault(setForAttrs);
            desc.setIndependentRightsOfChildObjects(independentChildren);
            role.setRights(desc);
            configuration.getRoles().add(role);
            rolesByFqn.put("Role." + name, role); //$NON-NLS-1$
            return role;
        }

        Catalog addCatalog(String name) {
            Catalog catalog = MdClassFactory.eINSTANCE.createCatalog();
            catalog.setName(name);
            configuration.getCatalogs().add(catalog);
            return catalog;
        }

        CatalogAttribute addCatalogAttribute(Catalog catalog, String name) {
            CatalogAttribute attr = MdClassFactory.eINSTANCE.createCatalogAttribute();
            attr.setName(name);
            catalog.getAttributes().add(attr);
            return attr;
        }

        CatalogTabularSection addCatalogTabularSection(Catalog catalog, String name) {
            CatalogTabularSection ts = MdClassFactory.eINSTANCE.createCatalogTabularSection();
            ts.setName(name);
            catalog.getTabularSections().add(ts);
            return ts;
        }

        TabularSectionAttribute addTabularSectionAttribute(CatalogTabularSection ts, String name) {
            TabularSectionAttribute attr = MdClassFactory.eINSTANCE.createTabularSectionAttribute();
            attr.setName(name);
            ts.getAttributes().add(attr);
            return attr;
        }

        Field addStandardField(com._1c.g5.v8.dt.mcore.FieldSource source, String name, String nameRu) {
            Field field = McoreFactory.eINSTANCE.createField();
            field.setName(name);
            field.setNameRu(nameRu);
            field.setFieldIdPrefix("StandardAttribute"); //$NON-NLS-1$
            source.getFields().add(field);
            return field;
        }

        private static IRightInfosService createRightInfosStub() {
            Right rRead = right("Read", "Чтение"); //$NON-NLS-1$ //$NON-NLS-2$
            Right rInsert = right("Insert", "Добавление"); //$NON-NLS-1$ //$NON-NLS-2$
            Right rUpdate = right("Update", "Изменение"); //$NON-NLS-1$ //$NON-NLS-2$
            Right rDelete = right("Delete", "Удаление"); //$NON-NLS-1$ //$NON-NLS-2$
            Right rView = right("View", "Просмотр"); //$NON-NLS-1$ //$NON-NLS-2$
            Right rEdit = right("Edit", "Редактирование"); //$NON-NLS-1$ //$NON-NLS-2$
            Right rUse = right("Use", "Использование"); //$NON-NLS-1$ //$NON-NLS-2$
            Right rThinClient = right("ThinClient", "ТонкийКлиент"); //$NON-NLS-1$ //$NON-NLS-2$

            Set<Right> configRights = new LinkedHashSet<>(List.of(rThinClient));
            Set<Right> catalogRights = new LinkedHashSet<>(List.of(rRead, rInsert, rUpdate, rDelete, rView, rEdit));
            Set<Right> attrRights = new LinkedHashSet<>(List.of(rView, rEdit));
            Set<Right> viewOnly = new LinkedHashSet<>(List.of(rView));
            Set<Right> useOnly = new LinkedHashSet<>(List.of(rUse));
            Set<Right> readView = new LinkedHashSet<>(List.of(rRead, rView));

            return (IRightInfosService) Proxy.newProxyInstance(
                    IRightInfosService.class.getClassLoader(),
                    new Class<?>[] {IRightInfosService.class},
                    (proxy, method, args) -> {
                        if ("getEClassRights".equals(method.getName()) && args != null && args.length == 2 //$NON-NLS-1$
                                && args[1] instanceof EClass eClass) {
                            if (MdClassPackage.Literals.CONFIGURATION.isSuperTypeOf(eClass)) {
                                return configRights;
                            }
                            if (MdClassPackage.Literals.CATALOG.isSuperTypeOf(eClass)) {
                                return catalogRights;
                            }
                            if (MdClassPackage.Literals.BASIC_FEATURE.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.BASIC_TABULAR_SECTION.isSuperTypeOf(eClass)
                                    || McorePackage.Literals.FIELD.isSuperTypeOf(eClass)
                                    || McorePackage.Literals.STANDARD_TABULAR_PART.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.FIELD.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.DIMENSION.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.RESOURCE.isSuperTypeOf(eClass)) {
                                return attrRights;
                            }
                            if (MdClassPackage.Literals.BASIC_COMMAND.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.SUBSYSTEM.isSuperTypeOf(eClass)) {
                                return viewOnly;
                            }
                            if (MdClassPackage.Literals.TABLE.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.RECALCULATION.isSuperTypeOf(eClass)) {
                                return readView;
                            }
                            if (MdClassPackage.Literals.FUNCTION.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.METHOD.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.OPERATION.isSuperTypeOf(eClass)
                                    || MdClassPackage.Literals.INTEGRATION_SERVICE_CHANNEL.isSuperTypeOf(eClass)) {
                                return useOnly;
                            }
                            return Set.of();
                        }
                        return Set.of();
                    });
        }
    }
}

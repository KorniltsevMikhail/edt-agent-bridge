package com.codepilot1c.core.edt.metadata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;
import org.junit.Test;

import com._1c.g5.v8.bm.core.IBmPlatformTransaction;
import com._1c.g5.v8.dt.form.model.Button;
import com._1c.g5.v8.dt.form.model.DynamicListExtInfo;
import com._1c.g5.v8.dt.form.model.Form;
import com._1c.g5.v8.dt.form.model.FormAttribute;
import com._1c.g5.v8.dt.form.model.FormFactory;
import com._1c.g5.v8.dt.mcore.AutoFont;
import com._1c.g5.v8.dt.mcore.Font;
import com._1c.g5.v8.dt.mcore.FontDef;
import com._1c.g5.v8.dt.mcore.FontRef;
import com._1c.g5.v8.dt.mcore.McoreFactory;
import com._1c.g5.v8.dt.mcore.Picture;
import com._1c.g5.v8.dt.mcore.PictureRef;
import com._1c.g5.v8.dt.mcore.StyleFont;
import com._1c.g5.v8.dt.mcore.Type;
import com._1c.g5.v8.dt.mcore.TypeDescription;
import com._1c.g5.v8.dt.mcore.TypeItem;
import com._1c.g5.v8.dt.metadata.dbview.AccountingRegisterDbViewDefs;
import com._1c.g5.v8.dt.metadata.dbview.CatalogDbViewDefs;
import com._1c.g5.v8.dt.metadata.dbview.DbViewFactory;
import com._1c.g5.v8.dt.metadata.dbview.DbViewSelectDef;
import com._1c.g5.v8.dt.metadata.dbview.DbViewTableDef;
import com._1c.g5.v8.dt.metadata.dbview.InformationRegisterDbViewDefs;
import com._1c.g5.v8.dt.metadata.mdclass.AccountingRegister;
import com._1c.g5.v8.dt.metadata.mdclass.Catalog;
import com._1c.g5.v8.dt.metadata.mdclass.CommonPicture;
import com._1c.g5.v8.dt.metadata.mdclass.Configuration;
import com._1c.g5.v8.dt.metadata.mdclass.InformationRegister;
import com._1c.g5.v8.dt.metadata.mdclass.MdClassFactory;
import com._1c.g5.v8.dt.metadata.mdclass.StyleItem;
import com._1c.g5.v8.dt.platform.model.PlatformFactory;
import com._1c.g5.v8.dt.platform.model.PlatformPicture;
import com._1c.g5.v8.dt.platform.registries.IFontRegistry;
import com._1c.g5.v8.dt.platform.registries.ISystemPictureRegistry;
import com._1c.g5.v8.dt.platform.version.Version;

/**
 * Verifies DynamicListExtInfo auto-initialization + mainTable resolution and
 * Button font/picture updates, validation, and inspection.
 */
public class FormDynamicListAndButtonAppearanceTest {

    @Test
    public void dynamicListAttributeTypeInitializesExtInfoAndSupportsMainTable() throws Exception {
        Configuration configuration = MdClassFactory.eINSTANCE.createConfiguration();
        Catalog catalog = MdClassFactory.eINSTANCE.createCatalog();
        catalog.setName("Номенклатура"); //$NON-NLS-1$
        CatalogDbViewDefs catalogDefs = DbViewFactory.eINSTANCE.createCatalogDbViewDefs();
        DbViewTableDef catalogView = DbViewFactory.eINSTANCE.createDbViewTableDef();
        catalogView.setName("Catalog.Номенклатура"); //$NON-NLS-1$
        catalogView.setNameRu("Справочник.Номенклатура"); //$NON-NLS-1$
        catalogDefs.setMainView(catalogView);
        catalog.setDbViewDefs(catalogDefs);
        configuration.getCatalogs().add(catalog);

        InformationRegister register = MdClassFactory.eINSTANCE.createInformationRegister();
        register.setName("Цены"); //$NON-NLS-1$
        InformationRegisterDbViewDefs regDefs = DbViewFactory.eINSTANCE.createInformationRegisterDbViewDefs();
        DbViewTableDef regMain = DbViewFactory.eINSTANCE.createDbViewTableDef();
        regMain.setName("InformationRegister.Цены"); //$NON-NLS-1$
        regMain.setNameRu("РегистрСведений.Цены"); //$NON-NLS-1$
        DbViewSelectDef regSliceLast = DbViewFactory.eINSTANCE.createDbViewSelectDef();
        regSliceLast.setName("InformationRegister.Цены.SliceLast"); //$NON-NLS-1$
        regSliceLast.setNameRu("РегистрСведений.Цены.СрезПоследних"); //$NON-NLS-1$
        regDefs.setMainView(regMain);
        regDefs.setSliceSelectViewLast(regSliceLast);
        register.setDbViewDefs(regDefs);
        configuration.getInformationRegisters().add(register);

        AccountingRegister accRegister = MdClassFactory.eINSTANCE.createAccountingRegister();
        accRegister.setName("Хозрасчетный"); //$NON-NLS-1$
        AccountingRegisterDbViewDefs accDefs = DbViewFactory.eINSTANCE.createAccountingRegisterDbViewDefs();
        DbViewSelectDef accRecs = DbViewFactory.eINSTANCE.createDbViewSelectDef();
        accRecs.setName("AccountingRegister.Хозрасчетный.RecordsWithExtDimensions"); //$NON-NLS-1$
        accRecs.setNameRu("РегистрБухгалтерии.Хозрасчетный.ДвиженияССубконто"); //$NON-NLS-1$
        accDefs.setRecordsWithExtDimensionSelectView(accRecs);
        accRegister.setDbViewDefs(accDefs);
        configuration.getAccountingRegisters().add(accRegister);

        Type dynamicListType = createType("DynamicList", "ДинамическийСписок"); //$NON-NLS-1$ //$NON-NLS-2$
        Type stringType = createType("String", "Строка"); //$NON-NLS-1$ //$NON-NLS-2$
        Map<String, TypeItem> preResolved = new LinkedHashMap<>();
        preResolved.put("DynamicList", dynamicListType); //$NON-NLS-1$
        preResolved.put("ДинамическийСписок", dynamicListType); //$NON-NLS-1$
        preResolved.put("String", stringType); //$NON-NLS-1$

        Form form = FormFactory.eINSTANCE.createForm();
        FormAttribute attr = FormFactory.eINSTANCE.createFormAttribute();
        attr.setName("СписокТоваров"); //$NON-NLS-1$
        attr.setId(1);
        form.getAttributes().add(attr);

        IBmPlatformTransaction fakeTx = (IBmPlatformTransaction) Proxy.newProxyInstance(
                IBmPlatformTransaction.class.getClassLoader(),
                new Class<?>[] { IBmPlatformTransaction.class },
                (proxy, method, args) -> {
                    if ("toTransactionObject".equals(method.getName()) && args != null && args.length == 1) { //$NON-NLS-1$
                        return args[0];
                    }
                    return null;
                });

        EdtMetadataService service = new EdtMetadataService();
        Method applyType = EdtMetadataService.class.getDeclaredMethod(
                "applyFormAttributeType", //$NON-NLS-1$
                com._1c.g5.v8.dt.form.model.AbstractFormAttribute.class,
                Object.class,
                IBmPlatformTransaction.class,
                Map.class,
                Configuration.class,
                Version.class);
        applyType.setAccessible(true);
        applyType.invoke(service, attr, "DynamicList", fakeTx, preResolved, configuration, Version.LATEST); //$NON-NLS-1$

        assertTrue("DynamicList type must initialize DynamicListExtInfo", //$NON-NLS-1$
                attr.getExtInfo() instanceof DynamicListExtInfo);
        DynamicListExtInfo extInfo = (DynamicListExtInfo) attr.getExtInfo();
        assertFalse(extInfo.isCustomQuery());
        assertTrue(extInfo.isDynamicDataRead());
        assertTrue(extInfo.isAutoFillAvailableFields());
        assertTrue(extInfo.isAutoSaveUserSettings());
        assertTrue(extInfo.isGetInvisibleFieldPresentations());

        Object propContext = newFormPropertyContext(form, configuration, Version.LATEST, true);
        Method applyAttrPatch = findApplyFormAttributePatchWithContext();

        // Direct mainTable key
        applyAttrPatch.invoke(service, attr, Map.of("mainTable", "Catalog.Номенклатура"), propContext); //$NON-NLS-1$ //$NON-NLS-2$
        assertSame(catalogView, extInfo.getMainTable());
        assertEquals("Catalog.Номенклатура", FormDynamicListHelper.inspect(extInfo).get("mainTable")); //$NON-NLS-1$ //$NON-NLS-2$

        // Nested extInfo.mainTable with Russian virtual table name
        applyAttrPatch.invoke(service, attr,
                Map.of("extInfo", Map.of("mainTable", "РегистрСведений.Цены.СрезПоследних")), propContext); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertSame(regSliceLast, extInfo.getMainTable());
        assertEquals("InformationRegister.Цены.SliceLast", FormDynamicListHelper.inspect(extInfo).get("mainTable")); //$NON-NLS-1$ //$NON-NLS-2$

        // Dotted extInfo.main_table with AccountingRegister virtual table
        applyAttrPatch.invoke(service, attr,
                Map.of("extInfo.main_table", "AccountingRegister.Хозрасчетный.RecordsWithExtDimensions"), propContext); //$NON-NLS-1$ //$NON-NLS-2$
        assertSame(accRecs, extInfo.getMainTable());

        // Clearing mainTable with null
        Map<String, Object> clearPatch = new LinkedHashMap<>();
        clearPatch.put("mainTable", null); //$NON-NLS-1$
        applyAttrPatch.invoke(service, attr, clearPatch, propContext);
        assertNull(extInfo.getMainTable());

        // Self-healing when an existing DynamicList attribute had null extInfo
        attr.setExtInfo(null);
        applyAttrPatch.invoke(service, attr,
                Map.of("main_table", "Справочник.Номенклатура", "dynamicDataRead", false), propContext); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(attr.getExtInfo() instanceof DynamicListExtInfo);
        DynamicListExtInfo healed = (DynamicListExtInfo) attr.getExtInfo();
        assertSame(catalogView, healed.getMainTable());
        assertFalse(healed.isDynamicDataRead());

        // Unknown mainTable fails with INVALID_PROPERTY_VALUE
        InvocationTargetException unknownEx = assertThrows(InvocationTargetException.class,
                () -> applyAttrPatch.invoke(service, attr, Map.of("mainTable", "Catalog.Missing"), propContext)); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(unknownEx.getCause() instanceof MetadataOperationException);
        assertEquals(MetadataOperationCode.INVALID_PROPERTY_VALUE,
                ((MetadataOperationException) unknownEx.getCause()).getCode());

        // Changing type away from DynamicList clears DynamicListExtInfo
        applyType.invoke(service, attr, "String", fakeTx, preResolved, configuration, Version.LATEST); //$NON-NLS-1$
        assertNull(attr.getExtInfo());
    }

    @Test
    public void buttonFontSupportsNamedRefsAutoDefClearAndInspection() throws Exception {
        Configuration configuration = MdClassFactory.eINSTANCE.createConfiguration();
        StyleItem customStyle = MdClassFactory.eINSTANCE.createStyleItem();
        customStyle.setName("КнопкаАкцент"); //$NON-NLS-1$
        StyleFont customStyleFont = McoreFactory.eINSTANCE.createStyleFont();
        customStyle.setAppearanceItem(customStyleFont);
        configuration.getStyleItems().add(customStyle);

        Font styleNormalFont = McoreFactory.eINSTANCE.createFontDef();
        Font systemGuiFont = McoreFactory.eINSTANCE.createFontDef();
        IFontRegistry registry = fakeFontRegistry(
                Map.of("Style.NormalTextFont", styleNormalFont), //$NON-NLS-1$
                Map.of("System.DefaultGUIFont", systemGuiFont)); //$NON-NLS-1$

        // Style.<Name> string shorthand
        Font parsedStyle = FormAppearancePropertyHelper.parseFont(
                "Style.NormalTextFont", configuration, Version.LATEST, registry, true); //$NON-NLS-1$
        assertTrue(parsedStyle instanceof FontRef);
        assertSame(styleNormalFont, ((FontRef) parsedStyle).getFont());
        Map<String, Object> describedStyle = FormAppearancePropertyHelper.describeFont(
                parsedStyle, Version.LATEST, registry);
        assertEquals("Style.NormalTextFont", describedStyle.get("ref")); //$NON-NLS-1$ //$NON-NLS-2$

        // sys:<Name> map with overrides
        Font parsedSys = FormAppearancePropertyHelper.parseFont(
                Map.of("ref", "sys:DefaultGUIFont", "bold", true, "height", 11.5), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                configuration, Version.LATEST, registry, true);
        assertTrue(parsedSys instanceof FontRef);
        FontRef sysRef = (FontRef) parsedSys;
        assertSame(systemGuiFont, sysRef.getFont());
        assertTrue(sysRef.isSetBold() && sysRef.isBold());
        assertTrue(sysRef.isSetHeight());
        assertEquals(11.5f, sysRef.getHeight(), 0.001f);
        Map<String, Object> describedSys = FormAppearancePropertyHelper.describeFont(
                sysRef, Version.LATEST, registry);
        assertEquals("System.DefaultGUIFont", describedSys.get("ref")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(Boolean.TRUE, describedSys.get("bold")); //$NON-NLS-1$

        // StyleItem.<Name> from configuration
        Font parsedStyleItem = FormAppearancePropertyHelper.parseFont(
                "StyleItem.КнопкаАкцент", configuration, Version.LATEST, registry, true); //$NON-NLS-1$
        assertTrue(parsedStyleItem instanceof FontRef);
        assertSame(customStyleFont, ((FontRef) parsedStyleItem).getFont());
        assertEquals("StyleItem.КнопкаАкцент", //$NON-NLS-1$
                FormAppearancePropertyHelper.describeFont(parsedStyleItem, Version.LATEST, registry).get("ref")); //$NON-NLS-1$

        // AutoFont with override
        Font parsedAuto = FormAppearancePropertyHelper.parseFont(
                Map.of("ref", "auto", "bold", true, "scale", 120), //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
                configuration, Version.LATEST, registry, true);
        assertTrue(parsedAuto instanceof AutoFont);
        AutoFont autoFont = (AutoFont) parsedAuto;
        assertTrue(autoFont.isBold());
        assertEquals(120, autoFont.getScale());

        // FontDef via EdtMetadataService.applyFormPropertySet on Button
        Button button = FormFactory.eINSTANCE.createButton();
        button.setName("КнопкаПечать"); //$NON-NLS-1$
        EdtMetadataService service = new EdtMetadataService();
        Method applyProps = EdtMetadataService.class.getDeclaredMethod(
                "applyFormPropertySet", EObject.class, Map.class); //$NON-NLS-1$
        applyProps.setAccessible(true);
        applyProps.invoke(service, button, Map.of("font", Map.of( //$NON-NLS-1$
                "faceName", "Arial", //$NON-NLS-1$ //$NON-NLS-2$
                "height", 10, //$NON-NLS-1$
                "bold", true, //$NON-NLS-1$
                "italic", true))); //$NON-NLS-1$
        assertTrue(button.getFont() instanceof FontDef);
        FontDef def = (FontDef) button.getFont();
        assertEquals("Arial", def.getFaceName()); //$NON-NLS-1$
        assertEquals(10f, def.getHeight(), 0.001f);
        assertTrue(def.isBold());
        assertTrue(def.isItalic());

        // Inspect exposes button font
        Method inspect = EdtMetadataService.class.getDeclaredMethod(
                "collectScalarProperties", EObject.class, boolean.class); //$NON-NLS-1$
        inspect.setAccessible(true);
        Map<?, ?> inspected = (Map<?, ?>) inspect.invoke(service, button, false);
        assertTrue(inspected.get("font") instanceof Map<?, ?>); //$NON-NLS-1$
        Map<?, ?> fontMap = (Map<?, ?>) inspected.get("font"); //$NON-NLS-1$
        assertEquals("Arial", fontMap.get("faceName")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(Boolean.TRUE, fontMap.get("bold")); //$NON-NLS-1$

        // Clear font with null
        Map<String, Object> clearFont = new LinkedHashMap<>();
        clearFont.put("font", null); //$NON-NLS-1$
        applyProps.invoke(service, button, clearFont);
        assertNull(button.getFont());

        // Reject invalid inputs
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parseFont(
                Map.of(), configuration, Version.LATEST, registry, true));
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parseFont(
                "Style.NoSuchFont", configuration, Version.LATEST, registry, true)); //$NON-NLS-1$
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parseFont(
                Map.of("bold", "not-a-bool"), configuration, Version.LATEST, registry, true)); //$NON-NLS-1$ //$NON-NLS-2$
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parseFont(
                Map.of("height", -5), configuration, Version.LATEST, registry, true)); //$NON-NLS-1$
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parseFont(
                Map.of("unknownKey", true), configuration, Version.LATEST, registry, true)); //$NON-NLS-1$
    }

    @Test
    public void buttonPictureSupportsCommonPictureStdPictureClearAndInspection() throws Exception {
        Configuration configuration = MdClassFactory.eINSTANCE.createConfiguration();
        CommonPicture commonPicture = MdClassFactory.eINSTANCE.createCommonPicture();
        commonPicture.setName("ПечатьДокумента"); //$NON-NLS-1$
        configuration.getCommonPictures().add(commonPicture);

        PlatformPicture stdPicture = PlatformFactory.eINSTANCE.createPlatformPicture();
        stdPicture.setName("WriteAndClose"); //$NON-NLS-1$
        stdPicture.setNameRu("ЗаписатьИЗакрыть"); //$NON-NLS-1$
        ISystemPictureRegistry stdRegistry = fakePictureRegistry(List.of(stdPicture));

        // CommonPicture via EdtMetadataService.applyFormPropertySet with configuration context
        Button button = FormFactory.eINSTANCE.createButton();
        button.setName("КнопкаПечать"); //$NON-NLS-1$
        EdtMetadataService service = new EdtMetadataService();
        Object propContext = newFormPropertyContext(FormFactory.eINSTANCE.createForm(), configuration, Version.LATEST, true);
        Method applyPropsWithCtx = findApplyFormPropertySetWithContext();

        applyPropsWithCtx.invoke(service, button, Map.of("picture", "CommonPicture.ПечатьДокумента"), propContext); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(button.getPicture() instanceof PictureRef);
        assertSame(commonPicture, ((PictureRef) button.getPicture()).getPicture());

        Method inspect = EdtMetadataService.class.getDeclaredMethod(
                "collectScalarProperties", EObject.class, boolean.class); //$NON-NLS-1$
        inspect.setAccessible(true);
        Map<?, ?> inspected = (Map<?, ?>) inspect.invoke(service, button, false);
        assertEquals("CommonPicture.ПечатьДокумента", inspected.get("picture")); //$NON-NLS-1$ //$NON-NLS-2$

        // Russian alias ОбщаяКартинка + object wrapper
        Picture ruCommon = FormAppearancePropertyHelper.parsePicture(
                Map.of("ref", "ОбщаяКартинка.ПечатьДокумента"), configuration, null, Version.LATEST, stdRegistry, true); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(ruCommon instanceof PictureRef);
        assertSame(commonPicture, ((PictureRef) ruCommon).getPicture());

        // StdPicture English and Russian
        Picture stdEn = FormAppearancePropertyHelper.parsePicture(
                "StdPicture.WriteAndClose", configuration, null, Version.LATEST, stdRegistry, true); //$NON-NLS-1$
        assertTrue(stdEn instanceof PictureRef);
        assertSame(stdPicture, ((PictureRef) stdEn).getPicture());
        assertEquals("StdPicture.WriteAndClose", FormAppearancePropertyHelper.describePicture(stdEn)); //$NON-NLS-1$

        Picture stdRu = FormAppearancePropertyHelper.parsePicture(
                "БиблиотекаКартинок.ЗаписатьИЗакрыть", configuration, null, Version.LATEST, stdRegistry, true); //$NON-NLS-1$
        assertTrue(stdRu instanceof PictureRef);
        assertSame(stdPicture, ((PictureRef) stdRu).getPicture());

        // Clear picture with empty string
        applyPropsWithCtx.invoke(service, button, Map.of("picture", ""), propContext); //$NON-NLS-1$ //$NON-NLS-2$
        assertNull(button.getPicture());

        // Missing CommonPicture / unknown StdPicture / bad prefix fail
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parsePicture(
                "CommonPicture.НетТакой", configuration, null, Version.LATEST, stdRegistry, true)); //$NON-NLS-1$
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parsePicture(
                "StdPicture.NoSuchIcon", configuration, null, Version.LATEST, stdRegistry, true)); //$NON-NLS-1$
        assertThrows(MetadataOperationException.class, () -> FormAppearancePropertyHelper.parsePicture(
                "InvalidPrefix.Icon", configuration, null, Version.LATEST, stdRegistry, true)); //$NON-NLS-1$
    }

    @Test
    public void validateNewGroupPropertiesValidatesButtonFontAndPictureDrafts() {
        EdtMetadataService service = new EdtMetadataService();
        Map<String, Object> addBtn = Map.of(
                "op", "add_button", //$NON-NLS-1$ //$NON-NLS-2$
                "name", "КнопкаДействие", //$NON-NLS-1$ //$NON-NLS-2$
                "command_name", "Действие", //$NON-NLS-1$ //$NON-NLS-2$
                "set", Map.of("picture", "CommonPicture.Значок", "font", Map.of("bold", true, "height", 11))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
        Map<String, Object> setBtn = Map.of(
                "op", "set_item", //$NON-NLS-1$ //$NON-NLS-2$
                "item_name", "КнопкаДействие", //$NON-NLS-1$ //$NON-NLS-2$
                "set", Map.of("picture", "StdPicture.Refresh", "font", "Style.NormalTextFont")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
        service.validateNewGroupProperties(List.of(addBtn, setBtn));

        Map<String, Object> badPicture = Map.of(
                "op", "set_item", //$NON-NLS-1$ //$NON-NLS-2$
                "item_name", "КнопкаДействие", //$NON-NLS-1$ //$NON-NLS-2$
                "set", Map.of("picture", "UnknownKind.Icon")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertThrows(MetadataOperationException.class,
                () -> service.validateNewGroupProperties(List.of(addBtn, badPicture)));

        Map<String, Object> badFont = Map.of(
                "op", "set_item", //$NON-NLS-1$ //$NON-NLS-2$
                "item_name", "КнопкаДействие", //$NON-NLS-1$ //$NON-NLS-2$
                "set", Map.of("font", Map.of("bold", "invalid"))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
        assertThrows(MetadataOperationException.class,
                () -> service.validateNewGroupProperties(List.of(addBtn, badFont)));
    }

    private static Type createType(String name, String nameRu) {
        Type type = McoreFactory.eINSTANCE.createType();
        type.setName(name);
        type.setNameRu(nameRu);
        return type;
    }

    private static Object newFormPropertyContext(
            Form form, Configuration configuration, Version version, boolean strict) throws Exception {
        Class<?> ctxClass = Class.forName(
                "com.codepilot1c.core.edt.metadata.EdtMetadataService$FormPropertyContext"); //$NON-NLS-1$
        var ctor = ctxClass.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(form, configuration, null, null, version, Boolean.valueOf(strict));
    }

    private static Method findApplyFormAttributePatchWithContext() throws Exception {
        Class<?> ctxClass = Class.forName(
                "com.codepilot1c.core.edt.metadata.EdtMetadataService$FormPropertyContext"); //$NON-NLS-1$
        Method method = EdtMetadataService.class.getDeclaredMethod(
                "applyFormAttributePatch", FormAttribute.class, Map.class, ctxClass); //$NON-NLS-1$
        method.setAccessible(true);
        return method;
    }

    private static Method findApplyFormPropertySetWithContext() throws Exception {
        Class<?> ctxClass = Class.forName(
                "com.codepilot1c.core.edt.metadata.EdtMetadataService$FormPropertyContext"); //$NON-NLS-1$
        Method method = EdtMetadataService.class.getDeclaredMethod(
                "applyFormPropertySet", EObject.class, Map.class, ctxClass); //$NON-NLS-1$
        method.setAccessible(true);
        return method;
    }

    private static IFontRegistry fakeFontRegistry(Map<String, Font> styleFonts, Map<String, Font> systemFonts) {
        return (IFontRegistry) Proxy.newProxyInstance(
                IFontRegistry.class.getClassLoader(),
                new Class<?>[] { IFontRegistry.class },
                (proxy, method, args) -> switch (method.getName()) {
                    case "getStyleFonts" -> styleFonts; //$NON-NLS-1$
                    case "getSystemFonts" -> systemFonts; //$NON-NLS-1$
                    case "getFont" -> { //$NON-NLS-1$
                        if (args != null && args.length > 0 && args[0] instanceof String key) {
                            Font hit = styleFonts.get(key);
                            yield hit != null ? hit : systemFonts.get(key);
                        }
                        yield null;
                    }
                    default -> Map.of();
                });
    }

    private static ISystemPictureRegistry fakePictureRegistry(Collection<Picture> pictures) {
        return (ISystemPictureRegistry) Proxy.newProxyInstance(
                ISystemPictureRegistry.class.getClassLoader(),
                new Class<?>[] { ISystemPictureRegistry.class },
                (proxy, method, args) -> switch (method.getName()) {
                    case "getAllPictures" -> pictures; //$NON-NLS-1$
                    case "getPicture" -> { //$NON-NLS-1$
                        String key = args != null && args.length > 0 && args[0] instanceof String s ? s : null;
                        if (key != null) {
                            for (Picture pic : pictures) {
                                if (pic instanceof PlatformPicture pp
                                        && (key.equals("StdPicture." + pp.getName()) || key.equals(pp.getName()))) { //$NON-NLS-1$
                                    yield pic;
                                }
                            }
                        }
                        yield null;
                    }
                    default -> null;
                });
    }
}

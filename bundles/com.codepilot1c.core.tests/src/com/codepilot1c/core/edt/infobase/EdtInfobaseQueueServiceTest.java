// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.infobase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.junit.Before;
import org.junit.Test;

import com.codepilot1c.core.tools.ToolResult;
import com.codepilot1c.core.tools.development.EdtInfobaseQueueTool;
import com.google.gson.Gson;

public class EdtInfobaseQueueServiceTest {

    private static final String PROJECT = "uso_project"; //$NON-NLS-1$
    private static final String BASE_UUID = "46a7fdde-458c-4d7a-9964-b32a2e282777"; //$NON-NLS-1$
    private static final String OTHER_UUID = "b7240dc8-227c-4a32-9b06-9b9d0389aa0a"; //$NON-NLS-1$

    private static final String FILE_COMMON_MODULE = "src/CommonModules/МойМодуль/Module.bsl"; //$NON-NLS-1$
    private static final String FILE_COMMON_MODULE_MDO = "src/CommonModules/МойМодуль/МойМодуль.mdo"; //$NON-NLS-1$
    private static final String URI_COMMON_MODULE = "bm://uso_project/CommonModule.МойМодуль"; //$NON-NLS-1$

    private static final String FILE_FORM_MODULE = "src/Documents/Заказ/Forms/ФормаДокумента/Module.bsl"; //$NON-NLS-1$
    private static final String FILE_FORM_XML = "src/Documents/Заказ/Forms/ФормаДокумента/Form.form"; //$NON-NLS-1$
    private static final String URI_FORM = "bm://uso_project/Document.Заказ.Form.ФормаДокумента"; //$NON-NLS-1$

    private static final String FILE_DELETED_FORM = "src/Documents/Заказ/Forms/УдаленнаяФорма/Form.form"; //$NON-NLS-1$
    private static final String URI_DELETED_PARENT = "unresolved:/uso_project/Document.Заказ"; //$NON-NLS-1$

    private static final String FILE_README = "README.md"; //$NON-NLS-1$

    private FakeGateway gateway;
    private EdtInfobaseQueueService service;

    private static final class FakeGateway implements EdtInfobaseQueueService.Gateway {
        String syncState = EdtInfobaseQueueService.STATE_SYNCHRONIZED;
        String strategyId = "com._1c.g5.v8.dt.platform.services.core.infobases.sync.onDemandStrategy"; //$NON-NLS-1$
        final Map<String, EdtInfobaseQueueService.QueueItem> queued = new LinkedHashMap<>();
        final Map<String, List<String>> addResolutions = new LinkedHashMap<>();
        final Map<String, List<String>> removeResolutions = new LinkedHashMap<>();
        final Map<String, EdtInfobaseQueueService.QueueItem> metadataByUri = new LinkedHashMap<>();
        final List<String> callOrder = new ArrayList<>();
        final List<List<String>> refreshedBatches = new ArrayList<>();
        String lastBaseUuid;
        int uiRefreshes;

        FakeGateway() {
            metadataByUri.put(URI_COMMON_MODULE, new EdtInfobaseQueueService.QueueItem(
                    URI_COMMON_MODULE, "CommonModule.МойМодуль", FILE_COMMON_MODULE_MDO)); //$NON-NLS-1$
            metadataByUri.put(URI_FORM, new EdtInfobaseQueueService.QueueItem(
                    URI_FORM, "Document.Заказ.Form.ФормаДокумента", FILE_FORM_XML)); //$NON-NLS-1$
            metadataByUri.put(URI_DELETED_PARENT, new EdtInfobaseQueueService.QueueItem(
                    URI_DELETED_PARENT, "Document.Заказ", "")); //$NON-NLS-1$ //$NON-NLS-2$

            addResolutions.put(FILE_COMMON_MODULE, List.of(URI_COMMON_MODULE));
            addResolutions.put(FILE_COMMON_MODULE_MDO, List.of(URI_COMMON_MODULE));
            addResolutions.put(FILE_FORM_MODULE, List.of(URI_FORM));
            addResolutions.put(FILE_FORM_XML, List.of(URI_FORM));

            removeResolutions.put(FILE_COMMON_MODULE, List.of(URI_COMMON_MODULE));
            removeResolutions.put(FILE_COMMON_MODULE_MDO, List.of(URI_COMMON_MODULE));
            removeResolutions.put(FILE_FORM_MODULE, List.of(URI_FORM));
            removeResolutions.put(FILE_FORM_XML, List.of(URI_FORM));
        }

        @Override
        public EdtInfobaseQueueService.QueueSnapshot inspect(String project, String baseUuid) {
            if (!PROJECT.equals(project)) {
                throw new IllegalArgumentException("Open EDT project required: " + project); //$NON-NLS-1$
            }
            String effectiveUuid = baseUuid == null ? BASE_UUID : baseUuid;
            lastBaseUuid = effectiveUuid;
            String eqState;
            if (!EdtInfobaseQueueService.STATE_SYNCHRONIZED.equals(syncState)) {
                eqState = "NOT_EQUAL"; //$NON-NLS-1$
            } else {
                eqState = queued.isEmpty() ? EdtInfobaseQueueService.EQUALITY_EQUAL : "NOT_EQUAL"; //$NON-NLS-1$
            }
            return new EdtInfobaseQueueService.QueueSnapshot(
                    project,
                    effectiveUuid,
                    OTHER_UUID.equals(effectiveUuid) ? "uso_other" : "uso2_korniltsev", //$NON-NLS-1$ //$NON-NLS-2$
                    syncState,
                    eqState,
                    strategyId,
                    List.copyOf(queued.values()));
        }

        @Override
        public void refreshFiles(String project, List<String> normalizedPaths) {
            callOrder.add("refreshFiles"); //$NON-NLS-1$
            refreshedBatches.add(List.copyOf(normalizedPaths));
        }

        @Override
        public List<EdtInfobaseQueueService.FileResolution> resolveFiles(
                String project, List<String> normalizedPaths, boolean forAdd, boolean deleted) {
            callOrder.add("resolveFiles:" + (forAdd ? "add" : "remove") + ":" + deleted); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
            List<EdtInfobaseQueueService.FileResolution> out = new ArrayList<>();
            for (String path : normalizedPaths) {
                if (deleted && FILE_DELETED_FORM.equals(path)) {
                    out.add(new EdtInfobaseQueueService.FileResolution(
                            path, path, false, List.of(URI_DELETED_PARENT), null));
                    continue;
                }
                Map<String, List<String>> table = forAdd ? addResolutions : removeResolutions;
                List<String> uris = table.getOrDefault(path, List.of());
                boolean exists = !FILE_DELETED_FORM.equals(path);
                String reason = uris.isEmpty()
                        ? (exists ? "not_exportable_file" : "file_not_found_and_no_fqn") //$NON-NLS-1$ //$NON-NLS-2$
                        : null;
                out.add(new EdtInfobaseQueueService.FileResolution(path, path, exists, uris, reason));
            }
            return out;
        }

        @Override
        public void addUris(String project, String baseUuid, Collection<String> uris) {
            callOrder.add("addUris"); //$NON-NLS-1$
            lastBaseUuid = baseUuid;
            for (String uri : uris) {
                queued.put(uri, metadataByUri.getOrDefault(
                        uri, new EdtInfobaseQueueService.QueueItem(uri, "", ""))); //$NON-NLS-1$ //$NON-NLS-2$
            }
        }

        @Override
        public void removeUris(String project, String baseUuid, Collection<String> uris) {
            callOrder.add("removeUris"); //$NON-NLS-1$
            lastBaseUuid = baseUuid;
            for (String uri : uris) {
                queued.remove(uri);
            }
        }

        @Override
        public void clearUris(String project, String baseUuid) {
            callOrder.add("clearUris"); //$NON-NLS-1$
            lastBaseUuid = baseUuid;
            queued.clear();
        }

        @Override
        public boolean refreshApplicationsView(String project) {
            uiRefreshes++;
            return true;
        }
    }

    @Before
    public void setUp() {
        gateway = new FakeGateway();
        service = new EdtInfobaseQueueService(gateway);
    }

    @Test
    public void listEmptyQueueReportsEqualAndZeroCount() throws Exception {
        Map<String, Object> result = service.list(Map.of("project", PROJECT)); //$NON-NLS-1$
        assertEquals("listed", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(PROJECT, result.get("project")); //$NON-NLS-1$
        assertEquals(BASE_UUID, result.get("base_uuid")); //$NON-NLS-1$
        assertEquals("SYNCHRONIZED", result.get("synchronization_state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("EQUAL", result.get("equality")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(true, result.get("configuration_synchronized")); //$NON-NLS-1$
        assertEquals(0, result.get("queued_count")); //$NON-NLS-1$
        assertTrue(((List<?>) result.get("items")).isEmpty()); //$NON-NLS-1$
    }

    @Test
    public void addFilesRefreshesNormalizesDeduplicatesAndQueuesObjects() throws Exception {
        Map<String, Object> result = service.add(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of( //$NON-NLS-1$
                        ".\\src\\CommonModules\\МойМодуль\\Module.bsl", //$NON-NLS-1$
                        "/src/CommonModules/МойМодуль/Module.bsl", //$NON-NLS-1$
                        FILE_FORM_MODULE)));

        assertEquals("added", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(2, result.get("added_count")); //$NON-NLS-1$
        assertEquals(0, result.get("already_queued_count")); //$NON-NLS-1$
        assertEquals(0, result.get("unresolved_count")); //$NON-NLS-1$
        assertEquals(2, result.get("queued_count")); //$NON-NLS-1$
        assertEquals("NOT_EQUAL", result.get("equality")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(false, result.get("configuration_synchronized")); //$NON-NLS-1$
        assertEquals(true, result.get("ui_refreshed")); //$NON-NLS-1$
        assertEquals(List.of("refreshFiles", "resolveFiles:add:false", "addUris"), gateway.callOrder); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(List.of(FILE_COMMON_MODULE, FILE_FORM_MODULE), gateway.refreshedBatches.get(0));
    }

    @Test
    public void addWithRefreshFalseSkipsWorkspaceRefresh() throws Exception {
        Map<String, Object> result = service.add(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE), //$NON-NLS-1$
                "refresh", false)); //$NON-NLS-1$

        assertEquals("added", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, result.get("added_count")); //$NON-NLS-1$
        assertTrue(gateway.refreshedBatches.isEmpty());
        assertEquals(List.of("resolveFiles:add:false", "addUris"), gateway.callOrder); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Test
    public void addWithDeletedTrueSkipsRefreshAndQueuesParentUri() throws Exception {
        Map<String, Object> result = service.add(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_DELETED_FORM), //$NON-NLS-1$
                "deleted", true)); //$NON-NLS-1$

        assertEquals("added", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, result.get("added_count")); //$NON-NLS-1$
        assertEquals(List.of(URI_DELETED_PARENT), result.get("added_uris")); //$NON-NLS-1$
        assertTrue(gateway.refreshedBatches.isEmpty());
        assertEquals(List.of("resolveFiles:add:true", "addUris"), gateway.callOrder); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Test
    public void addAlreadyQueuedReportsUnchangedWithoutMutating() throws Exception {
        gateway.addUris(PROJECT, BASE_UUID, List.of(URI_COMMON_MODULE));
        gateway.callOrder.clear();

        Map<String, Object> result = service.add(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE), //$NON-NLS-1$
                "refresh", false)); //$NON-NLS-1$

        assertEquals("unchanged", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(0, result.get("added_count")); //$NON-NLS-1$
        assertEquals(1, result.get("already_queued_count")); //$NON-NLS-1$
        assertEquals(List.of(URI_COMMON_MODULE), result.get("already_queued_uris")); //$NON-NLS-1$
        assertEquals(0, gateway.uiRefreshes);
        assertEquals(List.of("resolveFiles:add:false"), gateway.callOrder); //$NON-NLS-1$
    }

    @Test
    public void addMixedResolvedAndUnresolvedQueuesResolvedAndReportsUnresolved() throws Exception {
        Map<String, Object> result = service.add(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE, FILE_README), //$NON-NLS-1$
                "refresh", false)); //$NON-NLS-1$

        assertEquals("added", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, result.get("added_count")); //$NON-NLS-1$
        assertEquals(1, result.get("unresolved_count")); //$NON-NLS-1$
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> unresolved = (List<Map<String, Object>>) result.get("unresolved_files"); //$NON-NLS-1$
        assertEquals(1, unresolved.size());
        assertEquals(FILE_README, unresolved.get(0).get("path")); //$NON-NLS-1$
        assertEquals("not_exportable_file", unresolved.get(0).get("reason")); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Test
    public void addAllUnresolvedFailsLoudly() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.add(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_README), //$NON-NLS-1$
                "refresh", false))); //$NON-NLS-1$
        assertTrue(ex.getMessage().contains("NO_EXPORTABLE_OBJECTS")); //$NON-NLS-1$
    }

    @Test
    public void removeByFileRestoresEqualWhenQueueBecomesEmpty() throws Exception {
        gateway.addUris(PROJECT, BASE_UUID, List.of(URI_COMMON_MODULE, URI_FORM));
        gateway.callOrder.clear();

        Map<String, Object> partial = service.remove(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE))); //$NON-NLS-1$
        assertEquals("removed", partial.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, partial.get("removed_count")); //$NON-NLS-1$
        assertEquals(1, partial.get("queued_count")); //$NON-NLS-1$
        assertEquals("NOT_EQUAL", partial.get("equality")); //$NON-NLS-1$ //$NON-NLS-2$

        Map<String, Object> last = service.remove(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_FORM_MODULE))); //$NON-NLS-1$
        assertEquals("removed", last.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, last.get("removed_count")); //$NON-NLS-1$
        assertEquals(0, last.get("queued_count")); //$NON-NLS-1$
        assertEquals("EQUAL", last.get("equality")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(true, last.get("configuration_synchronized")); //$NON-NLS-1$
    }

    @Test
    public void removeByExplicitUrisWorksForDeletedObjects() throws Exception {
        gateway.addUris(PROJECT, BASE_UUID, List.of(URI_DELETED_PARENT));
        gateway.callOrder.clear();

        Map<String, Object> result = service.remove(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "uris", List.of(URI_DELETED_PARENT, URI_COMMON_MODULE))); //$NON-NLS-1$

        assertEquals("removed", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, result.get("removed_count")); //$NON-NLS-1$
        assertEquals(1, result.get("not_queued_count")); //$NON-NLS-1$
        assertEquals(List.of(URI_DELETED_PARENT), result.get("removed_uris")); //$NON-NLS-1$
        assertEquals(List.of(URI_COMMON_MODULE), result.get("not_queued_uris")); //$NON-NLS-1$
        assertEquals(0, result.get("queued_count")); //$NON-NLS-1$
        assertEquals("EQUAL", result.get("equality")); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Test
    public void removeMatchesQueuedItemPathEvenWhenFileResolutionIsEmpty() throws Exception {
        gateway.addUris(PROJECT, BASE_UUID, List.of(URI_COMMON_MODULE));
        gateway.removeResolutions.remove(FILE_COMMON_MODULE_MDO);

        Map<String, Object> result = service.remove(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE_MDO))); //$NON-NLS-1$

        assertEquals("removed", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, result.get("removed_count")); //$NON-NLS-1$
        assertEquals(0, result.get("queued_count")); //$NON-NLS-1$
    }

    @Test
    public void removeRequiresFilesOrUris() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.remove(Map.of(
                "project", PROJECT))); //$NON-NLS-1$
        assertTrue(ex.getMessage().contains("files")); //$NON-NLS-1$
    }

    @Test
    public void clearEmptiesQueueAndRestoresEqual() throws Exception {
        gateway.addUris(PROJECT, BASE_UUID, List.of(URI_COMMON_MODULE, URI_FORM));
        gateway.callOrder.clear();

        Map<String, Object> cleared = service.clear(Map.of("project", PROJECT)); //$NON-NLS-1$
        assertEquals("cleared", cleared.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(2, cleared.get("cleared_count")); //$NON-NLS-1$
        assertEquals(0, cleared.get("queued_count")); //$NON-NLS-1$
        assertEquals("EQUAL", cleared.get("equality")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(1, gateway.uiRefreshes);

        Map<String, Object> noop = service.clear(Map.of("project", PROJECT)); //$NON-NLS-1$
        assertEquals("unchanged", noop.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(0, noop.get("cleared_count")); //$NON-NLS-1$
        assertEquals(1, gateway.uiRefreshes);
    }

    @Test
    public void mutationsFailFastWhenInfobaseNotConnectedUnsynchronizedOrBusy() {
        gateway.syncState = EdtInfobaseQueueService.STATE_NOT_CONNECTED;
        IllegalStateException notConn = assertThrows(IllegalStateException.class, () -> service.add(Map.of(
                "project", PROJECT, "files", List.of(FILE_COMMON_MODULE)))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(notConn.getMessage().contains("INFOBASE_NOT_CONNECTED")); //$NON-NLS-1$

        gateway.syncState = EdtInfobaseQueueService.STATE_UNSYNCHRONIZED;
        IllegalStateException unsync = assertThrows(IllegalStateException.class, () -> service.remove(Map.of(
                "project", PROJECT, "files", List.of(FILE_COMMON_MODULE)))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(unsync.getMessage().contains("INFOBASE_UNSYNCHRONIZED")); //$NON-NLS-1$

        gateway.syncState = EdtInfobaseQueueService.STATE_SYNCHRONIZING;
        IllegalStateException busy = assertThrows(IllegalStateException.class, () -> service.clear(Map.of(
                "project", PROJECT))); //$NON-NLS-1$
        assertTrue(busy.getMessage().contains("INFOBASE_BUSY")); //$NON-NLS-1$
    }

    @Test
    public void listStillSucceedsWhenUnsynchronized() throws Exception {
        gateway.syncState = EdtInfobaseQueueService.STATE_UNSYNCHRONIZED;
        Map<String, Object> result = service.list(Map.of("project", PROJECT)); //$NON-NLS-1$
        assertEquals("listed", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("UNSYNCHRONIZED", result.get("synchronization_state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(false, result.get("configuration_synchronized")); //$NON-NLS-1$
    }

    @Test
    public void explicitBaseUuidTargetsSelectedInfobaseAndValidatesFormat() throws Exception {
        Map<String, Object> result = service.add(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "base_uuid", OTHER_UUID, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE), //$NON-NLS-1$
                "refresh", false)); //$NON-NLS-1$
        assertEquals(OTHER_UUID, result.get("base_uuid")); //$NON-NLS-1$
        assertEquals("uso_other", result.get("base_name")); //$NON-NLS-1$ //$NON-NLS-2$

        IllegalArgumentException badUuid = assertThrows(IllegalArgumentException.class, () -> service.list(Map.of(
                "project", PROJECT, "base_uuid", "not-a-uuid"))); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertTrue(badUuid.getMessage().contains("Invalid UUID")); //$NON-NLS-1$
    }

    @Test
    public void pathNormalizationRejectsTraversalAndAbsolutePaths() {
        assertEquals("src/CommonModules/Foo/Module.bsl", //$NON-NLS-1$
                EdtInfobaseQueueService.normalizeProjectRelativePath(".\\src\\CommonModules\\Foo\\Module.bsl")); //$NON-NLS-1$
        assertEquals("src/Configuration/Configuration.mdo", //$NON-NLS-1$
                EdtInfobaseQueueService.normalizeProjectRelativePath("/src/Configuration/Configuration.mdo/")); //$NON-NLS-1$

        assertThrows(IllegalArgumentException.class,
                () -> EdtInfobaseQueueService.normalizeProjectRelativePath("../outside.bsl")); //$NON-NLS-1$
        assertThrows(IllegalArgumentException.class,
                () -> EdtInfobaseQueueService.normalizeProjectRelativePath("C:\\repo\\src\\a.bsl")); //$NON-NLS-1$
        assertThrows(IllegalArgumentException.class,
                () -> EdtInfobaseQueueService.normalizeProjectRelativePath("   ")); //$NON-NLS-1$
    }

    @Test
    public void extractFqnFromUriHandlesBmAndUnresolvedUris() {
        assertEquals("CommonModule.МойМодуль", //$NON-NLS-1$
                NativeInfobaseQueueGateway.extractFqnFromUri(URI.createURI(URI_COMMON_MODULE)));
        assertEquals("Document.Заказ", //$NON-NLS-1$
                NativeInfobaseQueueGateway.extractFqnFromUri(URI.createURI(URI_DELETED_PARENT)));
        assertEquals("", //$NON-NLS-1$
                NativeInfobaseQueueGateway.extractFqnFromUri(URI.createURI("platform:/resource/p/file.txt"))); //$NON-NLS-1$
    }

    @Test
    public void toolContractValidatesSchemaAndDispatchesAllActions() throws Exception {
        EdtInfobaseQueueTool tool = new EdtInfobaseQueueTool(service);
        assertEquals("edt_infobase_queue", tool.getName()); //$NON-NLS-1$
        assertTrue(tool.isMutating());
        @SuppressWarnings("unchecked")
        Map<String, Object> schema = new Gson().fromJson(tool.getParameterSchema(), Map.class);
        assertEquals("object", schema.get("type")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(Boolean.FALSE, schema.get("additionalProperties")); //$NON-NLS-1$

        ToolResult addRes = tool.execute(Map.of(
                "action", "add", //$NON-NLS-1$ //$NON-NLS-2$
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE), //$NON-NLS-1$
                "refresh", false)).get(); //$NON-NLS-1$
        assertTrue(addRes.getErrorMessage(), addRes.isSuccess());

        ToolResult listRes = tool.execute(Map.of(
                "action", "list", //$NON-NLS-1$ //$NON-NLS-2$
                "project", PROJECT)).get(); //$NON-NLS-1$
        assertTrue(listRes.getErrorMessage(), listRes.isSuccess());
        assertTrue(listRes.getContent().contains(URI_COMMON_MODULE));

        ToolResult badField = tool.execute(Map.of(
                "action", "list", //$NON-NLS-1$ //$NON-NLS-2$
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE))).get(); //$NON-NLS-1$
        assertFalse(badField.isSuccess());
        assertTrue(badField.getErrorMessage().contains("does not apply to action=list")); //$NON-NLS-1$

        ToolResult removeRes = tool.execute(Map.of(
                "action", "remove", //$NON-NLS-1$ //$NON-NLS-2$
                "project", PROJECT, //$NON-NLS-1$
                "files", List.of(FILE_COMMON_MODULE))).get(); //$NON-NLS-1$
        assertTrue(removeRes.getErrorMessage(), removeRes.isSuccess());

        ToolResult clearRes = tool.execute(Map.of(
                "action", "clear", //$NON-NLS-1$ //$NON-NLS-2$
                "project", PROJECT)).get(); //$NON-NLS-1$
        assertTrue(clearRes.getErrorMessage(), clearRes.isSuccess());
    }
}

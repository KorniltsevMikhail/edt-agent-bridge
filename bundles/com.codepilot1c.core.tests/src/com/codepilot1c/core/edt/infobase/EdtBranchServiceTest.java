// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.infobase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com._1c.g5.v8.dt.platform.services.core.infobases.InfobaseAssociationContext;
import com.codepilot1c.core.tools.ToolResult;
import com.codepilot1c.core.tools.development.EdtBranchTool;
import com.google.gson.Gson;

public class EdtBranchServiceTest {

    private static final String PROJECT = "wms_lite"; //$NON-NLS-1$
    private static final String IB_DEVELOP = "46a7fdde-458c-4d7a-9964-b32a2e282777"; //$NON-NLS-1$
    private static final String IB_MASTER = "b7240dc8-227c-4a32-9b06-9b9d0389aa0a"; //$NON-NLS-1$
    private static final String COMMIT_DEV = "1111111111111111111111111111111111111111"; //$NON-NLS-1$
    private static final String COMMIT_MASTER = "2222222222222222222222222222222222222222"; //$NON-NLS-1$

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private FakeGateway gateway;
    private EdtBranchService service;

    private static final class FakeGateway implements EdtBranchService.Gateway {
        String currentFullBranch = "refs/heads/develop"; //$NON-NLS-1$
        String headCommit = COMMIT_DEV;
        boolean detachedHead;
        boolean uncommittedChanges;
        boolean failLink;
        final Map<String, String> localBranches = new LinkedHashMap<>();
        final Map<String, String> references = new LinkedHashMap<>();
        final Map<String, EdtBranchService.InfobaseSummary> directInfobases = new LinkedHashMap<>();
        final List<String> callOrder = new ArrayList<>();
        boolean lastRefreshWorkspace;
        int uiRefreshes;
        int dirtyChecks;

        FakeGateway() {
            localBranches.put("refs/heads/develop", COMMIT_DEV); //$NON-NLS-1$
            localBranches.put("refs/heads/master", COMMIT_MASTER); //$NON-NLS-1$
            localBranches.put("refs/heads/feature/WMS-1082", COMMIT_DEV); //$NON-NLS-1$
            localBranches.put("refs/heads/feature/cli-only", COMMIT_DEV); //$NON-NLS-1$
            directInfobases.put("refs/heads/develop", //$NON-NLS-1$
                    new EdtBranchService.InfobaseSummary(IB_DEVELOP, "wms_develop", true)); //$NON-NLS-1$
            directInfobases.put("refs/heads/master", //$NON-NLS-1$
                    new EdtBranchService.InfobaseSummary(IB_MASTER, "wms_master", true)); //$NON-NLS-1$
            references.put("refs/heads/feature/WMS-1082", "refs/heads/develop"); //$NON-NLS-1$ //$NON-NLS-2$
        }

        @Override
        public EdtBranchService.BranchSnapshot inspect(String project) {
            if (!PROJECT.equals(project)) {
                throw new IllegalArgumentException("Open EDT project required: " + project); //$NON-NLS-1$
            }
            Map<String, EdtBranchService.BranchAssociation> associations = new LinkedHashMap<>();
            var allRefs = new java.util.LinkedHashSet<String>();
            allRefs.addAll(localBranches.keySet());
            allRefs.addAll(directInfobases.keySet());
            allRefs.addAll(references.keySet());
            for (String ref : allRefs) {
                String resolved = EdtBranchService.resolveCanonicalContext(ref, references);
                EdtBranchService.InfobaseSummary ib = directInfobases.get(resolved);
                if (ib != null) {
                    associations.put(ref, new EdtBranchService.BranchAssociation(
                            ref, references.get(ref), resolved, ib.uuid(), ib.name(), List.of(ib)));
                }
            }
            String currentShort = detachedHead || currentFullBranch == null
                    ? null : EdtBranchService.stripRefsHeads(currentFullBranch);
            return new EdtBranchService.BranchSnapshot(
                    project,
                    "C:\\Users\\test\\git\\wms_lite", //$NON-NLS-1$
                    currentShort,
                    currentFullBranch,
                    headCommit,
                    detachedHead,
                    new LinkedHashMap<>(localBranches),
                    new LinkedHashMap<>(references),
                    associations);
        }

        @Override
        public boolean hasUncommittedChanges(String project) {
            dirtyChecks++;
            return uncommittedChanges;
        }

        @Override
        public boolean isValidBranchName(String shortName) {
            return shortName != null && !shortName.isBlank()
                    && !shortName.contains(" ") && !shortName.contains("..") //$NON-NLS-1$ //$NON-NLS-2$
                    && !shortName.startsWith("/") && !shortName.endsWith("/"); //$NON-NLS-1$ //$NON-NLS-2$
        }

        @Override
        public void createBranch(String project, String shortName, String startPoint) {
            callOrder.add("createBranch:" + shortName + "@" + startPoint); //$NON-NLS-1$ //$NON-NLS-2$
            String commit = localBranches.get(startPoint);
            if (commit == null) {
                throw new IllegalArgumentException("Start point not found: " + startPoint); //$NON-NLS-1$
            }
            localBranches.put(EdtBranchService.REFS_HEADS + shortName, commit);
        }

        @Override
        public void deleteBranch(String project, String shortName) {
            callOrder.add("deleteBranch:" + shortName); //$NON-NLS-1$
            localBranches.remove(EdtBranchService.REFS_HEADS + shortName);
        }

        @Override
        public void checkoutBranch(String project, String shortName, boolean refreshWorkspace) {
            callOrder.add("checkoutBranch:" + shortName); //$NON-NLS-1$
            lastRefreshWorkspace = refreshWorkspace;
            String full = EdtBranchService.REFS_HEADS + shortName;
            if (!localBranches.containsKey(full)) {
                throw new IllegalStateException("Branch missing: " + full); //$NON-NLS-1$
            }
            currentFullBranch = full;
            headCommit = localBranches.get(full);
            detachedHead = false;
        }

        @Override
        public void linkContext(
                String project, String targetFullRef, String canonicalSourceFullRef, String infobaseUuid) {
            callOrder.add("linkContext:" + targetFullRef + "->" + canonicalSourceFullRef); //$NON-NLS-1$ //$NON-NLS-2$
            if (failLink) {
                throw new IllegalStateException("simulated link failure"); //$NON-NLS-1$
            }
            references.put(targetFullRef, canonicalSourceFullRef);
        }

        @Override
        public boolean refreshApplicationsView(String project) {
            callOrder.add("refreshApplicationsView"); //$NON-NLS-1$
            uiRefreshes++;
            return true;
        }
    }

    @Before
    public void setUp() {
        gateway = new FakeGateway();
        service = new EdtBranchService(gateway);
    }

    @Test
    public void statusReportsDirectReferencedAndUnassociatedBranches() throws Exception {
        Map<String, Object> onDevelop = service.status(Map.of("project", PROJECT)); //$NON-NLS-1$
        assertEquals("develop", onDevelop.get("current_branch")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", onDevelop.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(false, onDevelop.get("context_referenced")); //$NON-NLS-1$
        assertEquals(true, onDevelop.get("associated")); //$NON-NLS-1$

        gateway.currentFullBranch = "refs/heads/feature/WMS-1082"; //$NON-NLS-1$
        Map<String, Object> onReferenced = service.status(Map.of("project", PROJECT)); //$NON-NLS-1$
        assertEquals("feature/WMS-1082", onReferenced.get("current_branch")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", onReferenced.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(true, onReferenced.get("context_referenced")); //$NON-NLS-1$
        assertEquals(true, onReferenced.get("associated")); //$NON-NLS-1$

        gateway.currentFullBranch = "refs/heads/feature/cli-only"; //$NON-NLS-1$
        Map<String, Object> onUnassociated = service.status(Map.of("project", PROJECT)); //$NON-NLS-1$
        assertEquals("feature/cli-only", onUnassociated.get("current_branch")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(false, onUnassociated.get("associated")); //$NON-NLS-1$
        assertNull(onUnassociated.get("primary_infobase")); //$NON-NLS-1$
        assertFalse(((List<?>) onUnassociated.get("known_associated_branches")).isEmpty()); //$NON-NLS-1$
    }

    @Test
    public void createLinksContextBeforeCheckoutSoApplicationsNeverDrop() throws Exception {
        Map<String, Object> result = service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "feature/WMS-1299")); //$NON-NLS-1$ //$NON-NLS-2$

        assertEquals("created", result.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("feature/WMS-1299", result.get("branch")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", result.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(true, result.get("checked_out")); //$NON-NLS-1$
        assertEquals(true, result.get("infobase_inherited")); //$NON-NLS-1$
        assertEquals(true, result.get("associated")); //$NON-NLS-1$
        assertEquals(false, result.get("full_reload_required")); //$NON-NLS-1$
        assertEquals("refs/heads/feature/WMS-1299", gateway.currentFullBranch); //$NON-NLS-1$
        assertFalse(gateway.lastRefreshWorkspace);

        assertEquals(List.of(
                "createBranch:feature/WMS-1299@refs/heads/develop", //$NON-NLS-1$
                "linkContext:refs/heads/feature/WMS-1299->refs/heads/develop", //$NON-NLS-1$
                "checkoutBranch:feature/WMS-1299", //$NON-NLS-1$
                "refreshApplicationsView"), gateway.callOrder); //$NON-NLS-1$
    }

    @Test
    public void createFlattensReferenceChainToCanonicalRoot() throws Exception {
        gateway.currentFullBranch = "refs/heads/feature/WMS-1082"; //$NON-NLS-1$

        Map<String, Object> result = service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "refs/heads/feature/WMS-1082-sub")); //$NON-NLS-1$ //$NON-NLS-2$

        assertEquals("feature/WMS-1082-sub", result.get("branch")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", result.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", //$NON-NLS-1$
                gateway.references.get("refs/heads/feature/WMS-1082-sub")); //$NON-NLS-1$
    }

    @Test
    public void createFromDifferentCommitGuardsDirtyTreeAndRefreshesWhenClean() throws Exception {
        gateway.uncommittedChanges = true;
        IllegalStateException dirtyErr = assertThrows(IllegalStateException.class, () -> service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "hotfix/from-master", //$NON-NLS-1$ //$NON-NLS-2$
                "source_branch", "master"))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(dirtyErr.getMessage().contains("UNCOMMITTED_CHANGES")); //$NON-NLS-1$
        assertTrue(gateway.callOrder.isEmpty());

        // Same commit as HEAD is allowed even when working tree has uncommitted edits,
        // and does not even trigger a working-tree scan.
        int checksBeforeSameCommit = gateway.dirtyChecks;
        Map<String, Object> sameCommit = service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "feature/with-wip")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("feature/with-wip", sameCommit.get("current_branch")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(checksBeforeSameCommit, gateway.dirtyChecks);
        assertFalse(gateway.lastRefreshWorkspace);

        // Clean switch to master commit triggers Eclipse workspace refresh.
        gateway.uncommittedChanges = false;
        Map<String, Object> fromMaster = service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "hotfix/from-master", //$NON-NLS-1$ //$NON-NLS-2$
                "source_branch", "master")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/master", fromMaster.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(gateway.lastRefreshWorkspace);
    }

    @Test
    public void createRollsBackBranchWhenLinkContextFails() {
        gateway.failLink = true;
        assertThrows(IllegalStateException.class, () -> service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "feature/rollback-me"))); //$NON-NLS-1$ //$NON-NLS-2$

        assertFalse(gateway.localBranches.containsKey("refs/heads/feature/rollback-me")); //$NON-NLS-1$
        assertEquals("refs/heads/develop", gateway.currentFullBranch); //$NON-NLS-1$
        assertEquals(List.of(
                "createBranch:feature/rollback-me@refs/heads/develop", //$NON-NLS-1$
                "linkContext:refs/heads/feature/rollback-me->refs/heads/develop", //$NON-NLS-1$
                "deleteBranch:feature/rollback-me"), gateway.callOrder); //$NON-NLS-1$
    }

    @Test
    public void createRejectsMissingSourceInfobaseBeforeCreatingGitBranch() {
        gateway.currentFullBranch = "refs/heads/feature/cli-only"; //$NON-NLS-1$
        IllegalStateException err = assertThrows(IllegalStateException.class, () -> service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "feature/from-unlinked"))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(err.getMessage().contains("NO_SOURCE_INFOBASE")); //$NON-NLS-1$
        assertFalse(gateway.localBranches.containsKey("refs/heads/feature/from-unlinked")); //$NON-NLS-1$
        assertTrue(gateway.callOrder.isEmpty());
    }

    @Test
    public void createWithoutInheritOrCheckoutWorksAsRequested() throws Exception {
        gateway.currentFullBranch = "refs/heads/feature/cli-only"; //$NON-NLS-1$
        Map<String, Object> result = service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "feature/unlinked-ok", //$NON-NLS-1$ //$NON-NLS-2$
                "checkout", false, //$NON-NLS-1$
                "inherit_infobase", false)); //$NON-NLS-1$

        assertEquals(false, result.get("checked_out")); //$NON-NLS-1$
        assertEquals(false, result.get("infobase_inherited")); //$NON-NLS-1$
        assertEquals(true, result.get("full_reload_required")); //$NON-NLS-1$
        assertEquals("refs/heads/feature/cli-only", gateway.currentFullBranch); //$NON-NLS-1$
        assertTrue(gateway.localBranches.containsKey("refs/heads/feature/unlinked-ok")); //$NON-NLS-1$
    }

    @Test
    public void createRejectsExistingInvalidOrDetachedHead() {
        IllegalStateException exists = assertThrows(IllegalStateException.class, () -> service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "develop"))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(exists.getMessage().contains("BRANCH_ALREADY_EXISTS")); //$NON-NLS-1$

        IllegalArgumentException invalid = assertThrows(IllegalArgumentException.class, () -> service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "bad..name"))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(invalid.getMessage().contains("INVALID_BRANCH_NAME")); //$NON-NLS-1$

        gateway.detachedHead = true;
        gateway.currentFullBranch = COMMIT_DEV;
        IllegalStateException detached = assertThrows(IllegalStateException.class, () -> service.create(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "branch", "feature/from-detached"))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(detached.getMessage().contains("DETACHED_HEAD")); //$NON-NLS-1$
    }

    @Test
    public void linkContextRepairsExternallyCreatedBranchAndIsIdempotent() throws Exception {
        gateway.currentFullBranch = "refs/heads/feature/cli-only"; //$NON-NLS-1$

        Map<String, Object> first = service.linkContext(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "source_branch", "develop")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("linked", first.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("feature/cli-only", first.get("target_branch")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", first.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(false, first.get("already_linked")); //$NON-NLS-1$
        assertEquals(true, first.get("associated")); //$NON-NLS-1$
        assertEquals(false, first.get("full_reload_required")); //$NON-NLS-1$
        assertEquals(1, gateway.uiRefreshes);

        // Second call is idempotent and does not write .references again.
        gateway.callOrder.clear();
        Map<String, Object> second = service.linkContext(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "source_branch", "feature/WMS-1082")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(true, second.get("already_linked")); //$NON-NLS-1$
        assertEquals(List.of("refreshApplicationsView"), gateway.callOrder); //$NON-NLS-1$
    }

    @Test
    public void linkContextGuardsSelfLinkCircularAndExistingAssociation() throws Exception {
        IllegalArgumentException selfLink = assertThrows(IllegalArgumentException.class, () -> service.linkContext(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "source_branch", "develop"))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(selfLink.getMessage().contains("SELF_LINK_NOT_ALLOWED")); //$NON-NLS-1$

        // develop is referenced by feature/WMS-1082, so linking develop -> master must reject cycle.
        IllegalStateException circular = assertThrows(IllegalStateException.class, () -> service.linkContext(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "source_branch", "master", //$NON-NLS-1$ //$NON-NLS-2$
                "target_branch", "develop", //$NON-NLS-1$ //$NON-NLS-2$
                "force", true))); //$NON-NLS-1$
        assertTrue(circular.getMessage().contains("CIRCULAR_CONTEXT_REFERENCE")); //$NON-NLS-1$

        // feature/WMS-1082 already resolves to develop; relinking to master requires force=true.
        IllegalStateException existing = assertThrows(IllegalStateException.class, () -> service.linkContext(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "source_branch", "master", //$NON-NLS-1$ //$NON-NLS-2$
                "target_branch", "feature/WMS-1082"))); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(existing.getMessage().contains("TARGET_ALREADY_ASSOCIATED")); //$NON-NLS-1$

        Map<String, Object> forced = service.linkContext(Map.of(
                "project", PROJECT, //$NON-NLS-1$
                "source_branch", "master", //$NON-NLS-1$ //$NON-NLS-2$
                "target_branch", "feature/WMS-1082", //$NON-NLS-1$ //$NON-NLS-2$
                "force", true)); //$NON-NLS-1$
        assertEquals("refs/heads/master", forced.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(false, forced.get("already_linked")); //$NON-NLS-1$
    }

    @Test
    public void extractReferencesReadsChainedEdtAssociationContexts() {
        InfobaseAssociationContext dev = InfobaseAssociationContext.of("refs/heads/develop"); //$NON-NLS-1$
        InfobaseAssociationContext featA = InfobaseAssociationContext.of("refs/heads/feature/A", dev); //$NON-NLS-1$
        InfobaseAssociationContext featB = InfobaseAssociationContext.of("refs/heads/feature/B", featA); //$NON-NLS-1$

        Map<String, String> refs = NativeBranchGateway.extractReferences(List.of(dev, featB));
        assertEquals("refs/heads/feature/A", refs.get("refs/heads/feature/B")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", refs.get("refs/heads/feature/A")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", //$NON-NLS-1$
                EdtBranchService.resolveCanonicalContext("refs/heads/feature/B", refs)); //$NON-NLS-1$
    }

    @Test
    public void toolValidatesActionFieldsAndDispatchesCleanly() throws Exception {
        EdtBranchTool tool = new EdtBranchTool(service);
        assertEquals("edt_branch", tool.getName()); //$NON-NLS-1$
        assertNotNull(new Gson().fromJson(tool.getParameterSchema(), Map.class));

        ToolResult badField = tool.execute(Map.of(
                "action", "status", //$NON-NLS-1$ //$NON-NLS-2$
                "project", PROJECT, //$NON-NLS-1$
                "branch", "unexpected")).get(); //$NON-NLS-1$ //$NON-NLS-2$
        assertFalse(badField.isSuccess());
        assertTrue(badField.getErrorMessage().contains("does not apply")); //$NON-NLS-1$

        ToolResult ok = tool.execute(Map.of(
                "action", "create", //$NON-NLS-1$ //$NON-NLS-2$
                "project", PROJECT, //$NON-NLS-1$
                "branch", "feature/from-tool")).get(); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(ok.getErrorMessage(), ok.isSuccess());
        Map<?, ?> payload = new Gson().fromJson(ok.getContent(), Map.class);
        assertEquals("created", payload.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals("refs/heads/develop", payload.get("resolved_context")); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Test
    public void realJGitRepositoryCreateAndLinkContextEndToEnd() throws Exception {
        Path repoDir = tempFolder.newFolder("real-git-repo").toPath(); //$NON-NLS-1$
        try (Git git = Git.init().setInitialBranch("develop").setDirectory(repoDir.toFile()).call()) { //$NON-NLS-1$
            Files.writeString(repoDir.resolve("Configuration.mdo"), "<mdo/>", StandardCharsets.UTF_8); //$NON-NLS-1$ //$NON-NLS-2$
            git.add().addFilepattern("Configuration.mdo").call(); //$NON-NLS-1$
            git.commit().setAuthor("Test", "test@example.com").setMessage("init").call(); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

            Repository repo = git.getRepository();
            Map<String, String> refs = new LinkedHashMap<>();
            Map<String, EdtBranchService.InfobaseSummary> ibs = new LinkedHashMap<>();
            ibs.put("refs/heads/develop", new EdtBranchService.InfobaseSummary(IB_DEVELOP, "wms_dev", true)); //$NON-NLS-1$ //$NON-NLS-2$

            EdtBranchService.Gateway jgitGateway = new EdtBranchService.Gateway() {
                @Override
                public EdtBranchService.BranchSnapshot inspect(String project) throws Exception {
                    String full = repo.getFullBranch();
                    boolean detached = full == null || !full.startsWith(Constants.R_HEADS);
                    Map<String, String> locals = new LinkedHashMap<>();
                    for (var r : repo.getRefDatabase().getRefsByPrefix(Constants.R_HEADS)) {
                        locals.put(r.getName(), r.getObjectId().name());
                    }
                    Map<String, EdtBranchService.BranchAssociation> assocs = new LinkedHashMap<>();
                    for (String k : locals.keySet()) {
                        String resolved = EdtBranchService.resolveCanonicalContextSafe(k, refs);
                        var ib = ibs.get(resolved);
                        if (ib != null) {
                            assocs.put(k, new EdtBranchService.BranchAssociation(
                                    k, refs.get(k), resolved, ib.uuid(), ib.name(), List.of(ib)));
                        }
                    }
                    return new EdtBranchService.BranchSnapshot(
                            project, repoDir.toString(),
                            detached ? null : Repository.shortenRefName(full),
                            full, repo.resolve(Constants.HEAD).name(), detached,
                            locals, new LinkedHashMap<>(refs), assocs);
                }

                @Override
                public boolean hasUncommittedChanges(String project) throws Exception {
                    return !git.status().call().isClean();
                }

                @Override
                public boolean isValidBranchName(String shortName) {
                    return Repository.isValidRefName(Constants.R_HEADS + shortName);
                }

                @Override
                public void createBranch(String project, String shortName, String startPoint) throws Exception {
                    git.branchCreate().setName(shortName).setStartPoint(startPoint).setForce(false).call();
                }

                @Override
                public void deleteBranch(String project, String shortName) throws Exception {
                    git.branchDelete().setBranchNames(Constants.R_HEADS + shortName).setForce(true).call();
                }

                @Override
                public void checkoutBranch(String project, String shortName, boolean refreshWorkspace)
                        throws Exception {
                    git.checkout().setName(shortName).call();
                }

                @Override
                public void linkContext(
                        String project, String targetFullRef, String canonicalSourceFullRef, String infobaseUuid) {
                    refs.put(targetFullRef, canonicalSourceFullRef);
                }

                @Override
                public boolean refreshApplicationsView(String project) {
                    return true;
                }
            };

            EdtBranchService realService = new EdtBranchService(jgitGateway);
            Map<String, Object> created = realService.create(Map.of(
                    "project", PROJECT, //$NON-NLS-1$
                    "branch", "feature/WMS-9999")); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals("refs/heads/feature/WMS-9999", repo.getFullBranch()); //$NON-NLS-1$
            assertEquals("refs/heads/develop", refs.get("refs/heads/feature/WMS-9999")); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(true, created.get("associated")); //$NON-NLS-1$
            assertEquals(false, created.get("full_reload_required")); //$NON-NLS-1$

            // Simulate external git checkout -b outside EDT (no .references entry).
            git.checkout().setCreateBranch(true).setName("feature/external-cli").call(); //$NON-NLS-1$
            assertEquals(false, realService.status(Map.of("project", PROJECT)).get("associated")); //$NON-NLS-1$ //$NON-NLS-2$

            // Repair via link_context.
            Map<String, Object> linked = realService.linkContext(Map.of(
                    "project", PROJECT, //$NON-NLS-1$
                    "source_branch", "develop")); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals("linked", linked.get("state")); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals("refs/heads/develop", refs.get("refs/heads/feature/external-cli")); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(true, realService.status(Map.of("project", PROJECT)).get("associated")); //$NON-NLS-1$ //$NON-NLS-2$
        }
    }
}

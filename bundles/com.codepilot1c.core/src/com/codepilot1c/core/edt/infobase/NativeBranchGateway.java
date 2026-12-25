// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.infobase;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com._1c.g5.v8.dt.common.git.GitUtils;
import com._1c.g5.v8.dt.platform.services.core.infobases.IInfobaseAssociation;
import com._1c.g5.v8.dt.platform.services.core.infobases.IInfobaseAssociationManager;
import com._1c.g5.v8.dt.platform.services.core.infobases.InfobaseAssociationContext;
import com._1c.g5.v8.dt.platform.services.core.infobases.InfobaseAssociationSettings;
import com._1c.g5.v8.dt.platform.services.model.InfobaseReference;
import com.codepilot1c.core.edt.runtime.EdtRuntimeGateway;

/**
 * Native EDT / JGit implementation of {@link EdtBranchService.Gateway}.
 * Uses EDT's {@link IInfobaseAssociationManager} context references ({@code .references})
 * so new or repaired Git branches inherit the source branch's application binding and
 * {@code ConfigDumpInfo.xml} without triggering a full infobase reload.
 */
public final class NativeBranchGateway implements EdtBranchService.Gateway {

    private static final String APPLICATIONS_VIEW_ID = "com.e1c.g5.dt.applications.ui.view"; //$NON-NLS-1$

    private final EdtRuntimeGateway runtimeGateway;

    public NativeBranchGateway() {
        this(new EdtRuntimeGateway());
    }

    public NativeBranchGateway(EdtRuntimeGateway runtimeGateway) {
        this.runtimeGateway = Objects.requireNonNull(runtimeGateway, "runtimeGateway"); //$NON-NLS-1$
    }

    @Override
    public EdtBranchService.BranchSnapshot inspect(String projectName) throws Exception {
        IProject project = requireProject(projectName);
        Repository repo = requireRepository(project);

        String fullBranch = repo.getFullBranch();
        boolean detached = fullBranch == null || !fullBranch.startsWith(Constants.R_HEADS);
        String currentBranch = detached ? null : Repository.shortenRefName(fullBranch);
        ObjectId headId = repo.resolve(Constants.HEAD);
        String headCommit = headId == null ? null : headId.name();

        Map<String, String> localBranches = new LinkedHashMap<>();
        for (Ref ref : repo.getRefDatabase().getRefsByPrefix(Constants.R_HEADS)) {
            String name = ref.getName();
            ObjectId target = ref.getObjectId();
            if (target == null) {
                Ref peeled = repo.getRefDatabase().peel(ref);
                target = peeled.getPeeledObjectId() != null ? peeled.getPeeledObjectId() : peeled.getObjectId();
            }
            localBranches.put(name, target == null ? null : target.name());
        }

        IInfobaseAssociationManager assocManager = runtimeGateway.getInfobaseAssociationManager();
        Collection<InfobaseAssociationContext> contexts = assocManager.getAssociationContexts(project);
        Map<String, String> contextReferences = extractReferences(contexts);

        Set<String> allCandidateRefs = new LinkedHashSet<>();
        if (fullBranch != null && fullBranch.startsWith(Constants.R_HEADS)) {
            allCandidateRefs.add(fullBranch);
        }
        for (InfobaseAssociationContext ctx : contexts) {
            ctx.getContext().ifPresent(allCandidateRefs::add);
            for (InfobaseAssociationContext ref = ctx.getReference().orElse(null);
                    ref != null;
                    ref = ref.getReference().orElse(null)) {
                ref.getContext().ifPresent(allCandidateRefs::add);
            }
        }

        Map<String, EdtBranchService.BranchAssociation> associations = new LinkedHashMap<>();
        for (String candidate : allCandidateRefs) {
            String directRef = contextReferences.get(candidate);
            String resolved = EdtBranchService.resolveCanonicalContextSafe(candidate, contextReferences);
            Optional<IInfobaseAssociation> assocOpt = assocManager.getAssociation(
                    project, InfobaseAssociationContext.of(candidate));
            if (assocOpt.isPresent()) {
                associations.put(candidate, toAssociation(candidate, directRef, resolved, assocOpt.get()));
            }
        }

        String repoPath = repo.isBare()
                ? repo.getDirectory().getAbsolutePath()
                : repo.getWorkTree().getAbsolutePath();

        return new EdtBranchService.BranchSnapshot(
                project.getName(),
                repoPath,
                currentBranch,
                fullBranch,
                headCommit,
                detached,
                localBranches,
                contextReferences,
                associations);
    }

    @Override
    public boolean hasUncommittedChanges(String projectName) throws Exception {
        IProject project = requireProject(projectName);
        Repository repo = requireRepository(project);
        try (Git git = new Git(repo)) {
            Status status = git.status().call();
            return !status.isClean();
        }
    }

    @Override
    public boolean isValidBranchName(String shortName) {
        if (shortName == null || shortName.isBlank()) {
            return false;
        }
        return Repository.isValidRefName(Constants.R_HEADS + shortName);
    }

    @Override
    public void createBranch(String projectName, String shortName, String startPoint) throws Exception {
        IProject project = requireProject(projectName);
        Repository repo = requireRepository(project);
        try (Git git = new Git(repo)) {
            git.branchCreate()
                    .setName(shortName)
                    .setStartPoint(startPoint)
                    .setForce(false)
                    .call();
        }
    }

    @Override
    public void deleteBranch(String projectName, String shortName) throws Exception {
        IProject project = requireProject(projectName);
        Repository repo = requireRepository(project);
        try (Git git = new Git(repo)) {
            git.branchDelete()
                    .setBranchNames(Constants.R_HEADS + shortName)
                    .setForce(true)
                    .call();
        }
    }

    @Override
    public void checkoutBranch(String projectName, String shortName, boolean refreshWorkspace) throws Exception {
        IProject project = requireProject(projectName);
        Repository repo = requireRepository(project);
        try (Git git = new Git(repo)) {
            git.checkout()
                    .setName(shortName)
                    .call();
        }
        if (refreshWorkspace) {
            project.refreshLocal(IResource.DEPTH_INFINITE, new NullProgressMonitor());
        }
    }

    @Override
    public void linkContext(
            String projectName, String targetFullRef, String canonicalSourceFullRef, String infobaseUuid)
            throws Exception {
        IProject project = requireProject(projectName);
        UUID uuid = UUID.fromString(infobaseUuid);
        InfobaseReference infobase = runtimeGateway.getInfobaseManager()
                .findInfobaseByUuid(uuid)
                .orElseThrow(() -> new IllegalStateException("Registered EDT infobase not found: " + infobaseUuid)); //$NON-NLS-1$
        InfobaseAssociationContext linkedContext = InfobaseAssociationContext.of(
                InfobaseAssociationContext.of(targetFullRef),
                InfobaseAssociationContext.of(canonicalSourceFullRef));
        runtimeGateway.getInfobaseAssociationManager().associate(
                project,
                infobase,
                InfobaseAssociationSettings.alreadySynchronized(linkedContext));
    }

    @Override
    public boolean refreshApplicationsView(String projectName) {
        try {
            if (!PlatformUI.isWorkbenchRunning()) {
                return false;
            }
            IWorkbench workbench = PlatformUI.getWorkbench();
            if (workbench == null) {
                return false;
            }
            Display display = workbench.getDisplay();
            if (display == null || display.isDisposed()) {
                return false;
            }
            Runnable refreshAction = () -> {
                for (IWorkbenchWindow window : workbench.getWorkbenchWindows()) {
                    for (IWorkbenchPage page : window.getPages()) {
                        IViewPart view = page.findView(APPLICATIONS_VIEW_ID);
                        if (view != null) {
                            try {
                                Method update = view.getClass().getMethod("updateViewUsingCurrentSelection"); //$NON-NLS-1$
                                update.invoke(view);
                            } catch (ReflectiveOperationException ignored) {
                                // Ignore if ApplicationsView API differs.
                            }
                        }
                    }
                }
            };
            if (Display.getCurrent() == display) {
                refreshAction.run();
            } else {
                display.asyncExec(refreshAction);
            }
            return true;
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    static Map<String, String> extractReferences(Collection<InfobaseAssociationContext> contexts) {
        Map<String, String> refs = new LinkedHashMap<>();
        if (contexts == null) {
            return refs;
        }
        for (InfobaseAssociationContext ctx : contexts) {
            InfobaseAssociationContext cursor = ctx;
            Set<String> seen = new LinkedHashSet<>();
            while (cursor != null && cursor.getReference().isPresent()) {
                String from = cursor.getContext().orElse(null);
                InfobaseAssociationContext target = cursor.getReference().get();
                String to = target.getContext().orElse(null);
                if (from == null || to == null || !seen.add(from)) {
                    break;
                }
                refs.put(from, to);
                cursor = target;
            }
        }
        return refs;
    }

    private static EdtBranchService.BranchAssociation toAssociation(
            String fullRef, String directRef, String resolved, IInfobaseAssociation association) {
        InfobaseReference primary = association.getDefaultInfobase();
        String primaryUuid = primary != null && primary.getUuid() != null ? primary.getUuid().toString() : null;
        String primaryName = primary != null ? Objects.toString(primary.getName(), "") : ""; //$NON-NLS-1$ //$NON-NLS-2$
        List<EdtBranchService.InfobaseSummary> list = new ArrayList<>();
        for (InfobaseReference ref : association.getInfobases()) {
            if (ref == null || ref.getUuid() == null) {
                continue;
            }
            String id = ref.getUuid().toString();
            boolean isPrimary = id.equals(primaryUuid);
            if (primaryUuid == null) {
                primaryUuid = id;
                primaryName = Objects.toString(ref.getName(), ""); //$NON-NLS-1$
                isPrimary = true;
            }
            list.add(new EdtBranchService.InfobaseSummary(id, Objects.toString(ref.getName(), ""), isPrimary)); //$NON-NLS-1$
        }
        return new EdtBranchService.BranchAssociation(
                fullRef, directRef, resolved, primaryUuid, primaryName, List.copyOf(list));
    }

    private IProject requireProject(String projectName) {
        IProject project = runtimeGateway.resolveProject(projectName);
        if (project == null || !project.isAccessible()) {
            throw new IllegalArgumentException("Open EDT project required: " + projectName); //$NON-NLS-1$
        }
        return project;
    }

    private Repository requireRepository(IProject project) {
        Repository repo = GitUtils.getGitRepository(project);
        if (repo == null) {
            throw new IllegalStateException(
                    "EDT project is not connected to a Git repository: " + project.getName()); //$NON-NLS-1$
        }
        return repo;
    }
}

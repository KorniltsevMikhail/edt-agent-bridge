// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.infobase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Native EDT Git branch workflow that preserves EDT infobase associations and incremental
 * synchronization state ({@code ConfigDumpInfo.xml}) via {@code IInfobaseAssociationManager}
 * context references ({@code .references}).
 */
public final class EdtBranchService {

    public static final String REFS_HEADS = "refs/heads/"; //$NON-NLS-1$

    public record InfobaseSummary(String uuid, String name, boolean primary) {
        public Map<String, Object> toMap() {
            var out = new LinkedHashMap<String, Object>();
            out.put("uuid", uuid); //$NON-NLS-1$
            out.put("name", name == null ? "" : name); //$NON-NLS-1$ //$NON-NLS-2$
            out.put("primary", primary); //$NON-NLS-1$
            return out;
        }
    }

    public record BranchAssociation(
            String fullRef,
            String directReference,
            String resolvedContext,
            String primaryUuid,
            String primaryName,
            List<InfobaseSummary> infobases) {
        public boolean associated() {
            return primaryUuid != null && !primaryUuid.isBlank();
        }
    }

    public record BranchSnapshot(
            String project,
            String repositoryPath,
            String currentBranch,
            String fullBranch,
            String headCommit,
            boolean detachedHead,
            Map<String, String> localBranchCommits,
            Map<String, String> contextReferences,
            Map<String, BranchAssociation> associations) {
    }

    public interface Gateway {
        BranchSnapshot inspect(String project) throws Exception;

        boolean hasUncommittedChanges(String project) throws Exception;

        boolean isValidBranchName(String shortName);

        void createBranch(String project, String shortName, String startPoint) throws Exception;

        void deleteBranch(String project, String shortName) throws Exception;

        void checkoutBranch(String project, String shortName, boolean refreshWorkspace) throws Exception;

        void linkContext(String project, String targetFullRef, String canonicalSourceFullRef, String infobaseUuid)
                throws Exception;

        boolean refreshApplicationsView(String project);
    }

    private static final Object BRANCH_LOCK = new Object();
    private static final int MAX_REFERENCE_HOPS = 32;

    private final Gateway gateway;

    public EdtBranchService() {
        this(new NativeBranchGateway());
    }

    public EdtBranchService(Gateway gateway) {
        this.gateway = Objects.requireNonNull(gateway, "gateway"); //$NON-NLS-1$
    }

    public Map<String, Object> status(Map<String, Object> args) throws Exception {
        String project = requireString(args, "project"); //$NON-NLS-1$
        BranchSnapshot snap;
        synchronized (BRANCH_LOCK) {
            snap = gateway.inspect(project);
        }
        return buildStatusPayload(snap);
    }

    public Map<String, Object> create(Map<String, Object> args) throws Exception {
        String project = requireString(args, "project"); //$NON-NLS-1$
        String branchShort = normalizeBranchShortName(requireString(args, "branch")); //$NON-NLS-1$
        String branchFull = toFullBranchRef(branchShort);
        if (!gateway.isValidBranchName(branchShort)) {
            throw new IllegalArgumentException("INVALID_BRANCH_NAME: " + branchShort); //$NON-NLS-1$
        }
        String requestedSource = optionalString(args, "source_branch"); //$NON-NLS-1$
        boolean checkout = optionalBoolean(args, "checkout", true); //$NON-NLS-1$
        boolean inheritInfobase = optionalBoolean(args, "inherit_infobase", true); //$NON-NLS-1$
        boolean allowDirty = optionalBoolean(args, "allow_dirty", false); //$NON-NLS-1$

        synchronized (BRANCH_LOCK) {
            BranchSnapshot before = gateway.inspect(project);
            if (before.localBranchCommits().containsKey(branchFull)) {
                throw new IllegalStateException("BRANCH_ALREADY_EXISTS: " + branchShort); //$NON-NLS-1$
            }

            String sourceFull;
            String sourceShort;
            if (requestedSource == null) {
                if (before.detachedHead() || before.currentBranch() == null || before.fullBranch() == null) {
                    throw new IllegalStateException(
                            "DETACHED_HEAD: pass explicit source_branch when HEAD is detached"); //$NON-NLS-1$
                }
                sourceFull = before.fullBranch();
                sourceShort = before.currentBranch();
            } else {
                sourceShort = normalizeBranchShortName(requestedSource);
                sourceFull = toFullBranchRef(sourceShort);
                if (!before.localBranchCommits().containsKey(sourceFull)) {
                    throw new IllegalArgumentException("SOURCE_BRANCH_NOT_FOUND: " + sourceShort); //$NON-NLS-1$
                }
            }

            String sourceCommit = before.localBranchCommits().get(sourceFull);
            boolean commitChanges = checkout && !Objects.equals(sourceCommit, before.headCommit());
            if (commitChanges && !allowDirty && gateway.hasUncommittedChanges(project)) {
                throw new IllegalStateException(
                        "UNCOMMITTED_CHANGES: working tree has uncommitted changes and source_branch '" //$NON-NLS-1$
                                + sourceShort + "' points to a different commit than HEAD; " //$NON-NLS-1$
                                + "commit/stash changes or pass allow_dirty=true"); //$NON-NLS-1$
            }

            String canonicalSource = null;
            BranchAssociation sourceAssoc = null;
            if (inheritInfobase) {
                canonicalSource = resolveCanonicalContext(sourceFull, before.contextReferences());
                sourceAssoc = associationFor(before, sourceFull, canonicalSource);
                if (sourceAssoc == null || !sourceAssoc.associated()) {
                    throw new IllegalStateException(
                            "NO_SOURCE_INFOBASE: source branch '" + sourceShort //$NON-NLS-1$
                                    + "' has no associated EDT infobase; pass inherit_infobase=false " //$NON-NLS-1$
                                    + "or choose a source_branch from action=status"); //$NON-NLS-1$
                }
                if (branchFull.equals(canonicalSource)) {
                    throw new IllegalStateException("CIRCULAR_CONTEXT_REFERENCE: " + branchFull); //$NON-NLS-1$
                }
                if (isReferencedByAnotherContext(branchFull, before.contextReferences())) {
                    throw new IllegalStateException(
                            "CIRCULAR_CONTEXT_REFERENCE: another branch already references " + branchFull); //$NON-NLS-1$
                }
            }

            // 1. Create the Git branch ref without moving HEAD yet.
            gateway.createBranch(project, branchShort, sourceFull);

            // 2. Register .references BEFORE checkout so EDT's CheckoutListener sees the
            //    inherited association immediately and ApplicationsView never drops the app.
            if (inheritInfobase) {
                try {
                    gateway.linkContext(project, branchFull, canonicalSource, sourceAssoc.primaryUuid());
                } catch (Exception linkFailure) {
                    try {
                        gateway.deleteBranch(project, branchShort);
                    } catch (Exception rollbackFailure) {
                        linkFailure.addSuppressed(rollbackFailure);
                    }
                    throw linkFailure;
                }
            }

            // 3. Optionally switch HEAD to the new branch.
            if (checkout) {
                gateway.checkoutBranch(project, branchShort, commitChanges);
            }
            boolean uiRefreshed = gateway.refreshApplicationsView(project);

            // 4. Re-inspect and verify post-conditions.
            BranchSnapshot after = gateway.inspect(project);
            if (!after.localBranchCommits().containsKey(branchFull)) {
                throw new IllegalStateException("BRANCH_CREATE_VERIFICATION_FAILED: " + branchShort); //$NON-NLS-1$
            }
            if (checkout && !branchFull.equals(after.fullBranch())) {
                throw new IllegalStateException(
                        "BRANCH_CHECKOUT_VERIFICATION_FAILED: expected " + branchFull //$NON-NLS-1$
                                + " but HEAD is " + after.fullBranch()); //$NON-NLS-1$
            }

            String actualResolved = resolveCanonicalContext(branchFull, after.contextReferences());
            BranchAssociation afterAssoc = associationFor(after, branchFull, actualResolved);
            if (inheritInfobase) {
                if (afterAssoc == null || !afterAssoc.associated()
                        || !Objects.equals(sourceAssoc.primaryUuid(), afterAssoc.primaryUuid())) {
                    throw new IllegalStateException(
                            "INFOBASE_LINK_VERIFICATION_FAILED: branch '" + branchShort //$NON-NLS-1$
                                    + "' did not resolve to inherited infobase " + sourceAssoc.primaryUuid()); //$NON-NLS-1$
                }
            }

            var out = new LinkedHashMap<String, Object>();
            out.put("state", "created"); //$NON-NLS-1$ //$NON-NLS-2$
            out.put("project", project); //$NON-NLS-1$
            out.put("branch", branchShort); //$NON-NLS-1$
            out.put("full_branch", branchFull); //$NON-NLS-1$
            out.put("source_branch", sourceShort); //$NON-NLS-1$
            out.put("source_full_branch", sourceFull); //$NON-NLS-1$
            out.put("checked_out", checkout); //$NON-NLS-1$
            out.put("current_branch", after.currentBranch()); //$NON-NLS-1$
            out.put("head_commit", after.headCommit()); //$NON-NLS-1$
            out.put("infobase_inherited", inheritInfobase); //$NON-NLS-1$
            out.put("resolved_context", actualResolved); //$NON-NLS-1$
            out.put("associated", afterAssoc != null && afterAssoc.associated()); //$NON-NLS-1$
            out.put("primary_infobase", primaryInfobaseMap(afterAssoc)); //$NON-NLS-1$
            out.put("full_reload_required", !inheritInfobase); //$NON-NLS-1$
            out.put("ui_refreshed", uiRefreshed); //$NON-NLS-1$
            return out;
        }
    }

    public Map<String, Object> linkContext(Map<String, Object> args) throws Exception {
        String project = requireString(args, "project"); //$NON-NLS-1$
        String sourceShort = normalizeBranchShortName(requireString(args, "source_branch")); //$NON-NLS-1$
        String sourceFull = toFullBranchRef(sourceShort);
        String requestedTarget = optionalString(args, "target_branch"); //$NON-NLS-1$
        boolean force = optionalBoolean(args, "force", false); //$NON-NLS-1$

        synchronized (BRANCH_LOCK) {
            BranchSnapshot before = gateway.inspect(project);

            String targetFull;
            String targetShort;
            if (requestedTarget == null) {
                if (before.detachedHead() || before.currentBranch() == null || before.fullBranch() == null) {
                    throw new IllegalStateException(
                            "DETACHED_HEAD: pass explicit target_branch when HEAD is detached"); //$NON-NLS-1$
                }
                targetFull = before.fullBranch();
                targetShort = before.currentBranch();
            } else {
                targetShort = normalizeBranchShortName(requestedTarget);
                targetFull = toFullBranchRef(targetShort);
                if (!before.localBranchCommits().containsKey(targetFull)) {
                    throw new IllegalArgumentException("TARGET_BRANCH_NOT_FOUND: " + targetShort); //$NON-NLS-1$
                }
            }

            String canonicalSource = resolveCanonicalContext(sourceFull, before.contextReferences());
            BranchAssociation sourceAssoc = associationFor(before, sourceFull, canonicalSource);
            if (sourceAssoc == null || !sourceAssoc.associated()) {
                throw new IllegalStateException(
                        "NO_SOURCE_INFOBASE: source branch '" + sourceShort //$NON-NLS-1$
                                + "' has no associated EDT infobase; check action=status for known_associated_branches"); //$NON-NLS-1$
            }
            if (targetFull.equals(canonicalSource)) {
                throw new IllegalArgumentException(
                        "SELF_LINK_NOT_ALLOWED: target branch '" + targetShort //$NON-NLS-1$
                                + "' is already the canonical source context " + canonicalSource); //$NON-NLS-1$
            }

            String currentTargetResolved = resolveCanonicalContext(targetFull, before.contextReferences());
            BranchAssociation targetAssoc = associationFor(before, targetFull, currentTargetResolved);
            boolean alreadyLinked = Objects.equals(currentTargetResolved, canonicalSource)
                    && targetAssoc != null && targetAssoc.associated()
                    && Objects.equals(sourceAssoc.primaryUuid(), targetAssoc.primaryUuid());

            if (alreadyLinked) {
                boolean uiRefreshed = gateway.refreshApplicationsView(project);
                return buildLinkResult(project, targetShort, targetFull, sourceShort, canonicalSource,
                        true, targetAssoc, uiRefreshed);
            }

            if (targetAssoc != null && targetAssoc.associated() && !force) {
                throw new IllegalStateException(
                        "TARGET_ALREADY_ASSOCIATED: branch '" + targetShort //$NON-NLS-1$
                                + "' is already associated with infobase '" + targetAssoc.primaryName() //$NON-NLS-1$
                                + "' (" + targetAssoc.primaryUuid() + "); pass force=true to relink"); //$NON-NLS-1$ //$NON-NLS-2$
            }

            if (isReferencedByAnotherContext(targetFull, before.contextReferences())) {
                throw new IllegalStateException(
                        "CIRCULAR_CONTEXT_REFERENCE: another branch already references " + targetFull); //$NON-NLS-1$
            }

            gateway.linkContext(project, targetFull, canonicalSource, sourceAssoc.primaryUuid());
            boolean uiRefreshed = gateway.refreshApplicationsView(project);

            BranchSnapshot after = gateway.inspect(project);
            String afterResolved = resolveCanonicalContext(targetFull, after.contextReferences());
            BranchAssociation afterAssoc = associationFor(after, targetFull, afterResolved);
            if (afterAssoc == null || !afterAssoc.associated()
                    || !Objects.equals(sourceAssoc.primaryUuid(), afterAssoc.primaryUuid())) {
                throw new IllegalStateException(
                        "INFOBASE_LINK_VERIFICATION_FAILED: branch '" + targetShort //$NON-NLS-1$
                                + "' did not resolve to infobase " + sourceAssoc.primaryUuid()); //$NON-NLS-1$
            }

            return buildLinkResult(project, targetShort, targetFull, sourceShort, afterResolved,
                    false, afterAssoc, uiRefreshed);
        }
    }

    private static Map<String, Object> buildLinkResult(
            String project,
            String targetShort,
            String targetFull,
            String sourceShort,
            String resolvedContext,
            boolean alreadyLinked,
            BranchAssociation assoc,
            boolean uiRefreshed) {
        var out = new LinkedHashMap<String, Object>();
        out.put("state", "linked"); //$NON-NLS-1$ //$NON-NLS-2$
        out.put("project", project); //$NON-NLS-1$
        out.put("target_branch", targetShort); //$NON-NLS-1$
        out.put("target_full_branch", targetFull); //$NON-NLS-1$
        out.put("source_branch", sourceShort); //$NON-NLS-1$
        out.put("resolved_context", resolvedContext); //$NON-NLS-1$
        out.put("already_linked", alreadyLinked); //$NON-NLS-1$
        out.put("associated", assoc != null && assoc.associated()); //$NON-NLS-1$
        out.put("primary_infobase", primaryInfobaseMap(assoc)); //$NON-NLS-1$
        out.put("full_reload_required", false); //$NON-NLS-1$
        out.put("ui_refreshed", uiRefreshed); //$NON-NLS-1$
        return out;
    }

    private static Map<String, Object> buildStatusPayload(BranchSnapshot snap) {
        var out = new LinkedHashMap<String, Object>();
        out.put("project", snap.project()); //$NON-NLS-1$
        out.put("repository_path", snap.repositoryPath()); //$NON-NLS-1$
        out.put("current_branch", snap.currentBranch()); //$NON-NLS-1$
        out.put("full_branch", snap.fullBranch()); //$NON-NLS-1$
        out.put("head_commit", snap.headCommit()); //$NON-NLS-1$
        out.put("detached_head", snap.detachedHead()); //$NON-NLS-1$

        String currentContext = snap.fullBranch();
        String resolvedContext = currentContext == null ? null
                : resolveCanonicalContextSafe(currentContext, snap.contextReferences());
        boolean contextReferenced = currentContext != null && !Objects.equals(currentContext, resolvedContext);
        BranchAssociation currentAssoc = currentContext == null ? null
                : associationFor(snap, currentContext, resolvedContext);

        out.put("association_context", currentContext); //$NON-NLS-1$
        out.put("resolved_context", resolvedContext); //$NON-NLS-1$
        out.put("context_referenced", contextReferenced); //$NON-NLS-1$
        out.put("associated", currentAssoc != null && currentAssoc.associated()); //$NON-NLS-1$
        out.put("primary_infobase", primaryInfobaseMap(currentAssoc)); //$NON-NLS-1$
        out.put("infobases", currentAssoc == null ? List.of() //$NON-NLS-1$
                : currentAssoc.infobases().stream().map(InfobaseSummary::toMap).toList());

        var known = new ArrayList<Map<String, Object>>();
        var ordered = new TreeMap<>(snap.associations());
        for (var entry : ordered.entrySet()) {
            BranchAssociation assoc = entry.getValue();
            if (assoc == null || !assoc.associated()) {
                continue;
            }
            var row = new LinkedHashMap<String, Object>();
            row.put("branch", stripRefsHeads(assoc.fullRef())); //$NON-NLS-1$
            row.put("full_ref", assoc.fullRef()); //$NON-NLS-1$
            row.put("local_branch_exists", snap.localBranchCommits().containsKey(assoc.fullRef())); //$NON-NLS-1$
            row.put("resolved_context", assoc.resolvedContext()); //$NON-NLS-1$
            row.put("referenced", !Objects.equals(assoc.fullRef(), assoc.resolvedContext())); //$NON-NLS-1$
            row.put("primary_uuid", assoc.primaryUuid()); //$NON-NLS-1$
            row.put("primary_name", assoc.primaryName() == null ? "" : assoc.primaryName()); //$NON-NLS-1$ //$NON-NLS-2$
            known.add(row);
        }
        out.put("known_associated_branches", known); //$NON-NLS-1$

        var localBranches = new ArrayList<String>();
        for (String ref : new TreeMap<>(snap.localBranchCommits()).keySet()) {
            localBranches.add(stripRefsHeads(ref));
        }
        out.put("local_branches", localBranches); //$NON-NLS-1$
        return out;
    }

    private static Map<String, Object> primaryInfobaseMap(BranchAssociation assoc) {
        if (assoc == null || !assoc.associated()) {
            return null;
        }
        var m = new LinkedHashMap<String, Object>();
        m.put("uuid", assoc.primaryUuid()); //$NON-NLS-1$
        m.put("name", assoc.primaryName() == null ? "" : assoc.primaryName()); //$NON-NLS-1$ //$NON-NLS-2$
        return m;
    }

    private static BranchAssociation associationFor(
            BranchSnapshot snap, String fullRef, String resolvedContext) {
        BranchAssociation direct = snap.associations().get(fullRef);
        if (direct != null && direct.associated()) {
            return direct;
        }
        if (resolvedContext != null && !resolvedContext.equals(fullRef)) {
            return snap.associations().get(resolvedContext);
        }
        return direct;
    }

    static boolean isReferencedByAnotherContext(String candidateTarget, Map<String, String> references) {
        if (candidateTarget == null || references == null || references.isEmpty()) {
            return false;
        }
        for (var entry : references.entrySet()) {
            if (!candidateTarget.equals(entry.getKey()) && candidateTarget.equals(entry.getValue())) {
                return true;
            }
        }
        return false;
    }

    public static String resolveCanonicalContextSafe(String fullRef, Map<String, String> references) {
        try {
            return resolveCanonicalContext(fullRef, references);
        } catch (IllegalStateException cycleOrDepth) {
            return fullRef;
        }
    }

    public static String resolveCanonicalContext(String fullRef, Map<String, String> references) {
        if (fullRef == null || references == null || references.isEmpty()) {
            return fullRef;
        }
        String current = fullRef;
        Set<String> visited = new LinkedHashSet<>();
        visited.add(current);
        for (int hop = 0; hop < MAX_REFERENCE_HOPS; hop++) {
            String next = references.get(current);
            if (next == null || next.isBlank()) {
                return current;
            }
            if (!visited.add(next)) {
                throw new IllegalStateException("CIRCULAR_CONTEXT_REFERENCE: cycle detected at " + next); //$NON-NLS-1$
            }
            current = next;
        }
        throw new IllegalStateException("CONTEXT_REFERENCE_DEPTH_EXCEEDED: " + fullRef); //$NON-NLS-1$
    }

    public static String normalizeBranchShortName(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("Branch name is required"); //$NON-NLS-1$
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Branch name must not be blank"); //$NON-NLS-1$
        }
        if (trimmed.startsWith(REFS_HEADS)) {
            trimmed = trimmed.substring(REFS_HEADS.length());
        }
        if (trimmed.isEmpty() || trimmed.length() > 256 || trimmed.startsWith("refs/")) { //$NON-NLS-1$
            throw new IllegalArgumentException("INVALID_BRANCH_NAME: " + raw); //$NON-NLS-1$
        }
        return trimmed;
    }

    public static String toFullBranchRef(String shortName) {
        return REFS_HEADS + normalizeBranchShortName(shortName);
    }

    public static String stripRefsHeads(String ref) {
        if (ref == null) {
            return null;
        }
        return ref.startsWith(REFS_HEADS) ? ref.substring(REFS_HEADS.length()) : ref;
    }

    private static String requireString(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (!(value instanceof String s) || s.isBlank() || s.length() > 256) {
            throw new IllegalArgumentException(key + " is required"); //$NON-NLS-1$
        }
        return s.trim();
    }

    private static String optionalString(Map<String, Object> args, String key) {
        if (!args.containsKey(key) || args.get(key) == null) {
            return null;
        }
        Object value = args.get(key);
        if (!(value instanceof String s)) {
            throw new IllegalArgumentException(key + " must be string"); //$NON-NLS-1$
        }
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean optionalBoolean(Map<String, Object> args, String key, boolean fallback) {
        if (!args.containsKey(key) || args.get(key) == null) {
            return fallback;
        }
        Object value = args.get(key);
        if (!(value instanceof Boolean b)) {
            throw new IllegalArgumentException(key + " must be boolean"); //$NON-NLS-1$
        }
        return b.booleanValue();
    }
}

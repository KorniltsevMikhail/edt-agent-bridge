// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.infobase;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com._1c.g5.v8.bm.core.BmUriUtil;
import com._1c.g5.v8.bm.integration.IBmModel;
import com._1c.g5.v8.dt.core.platform.IResourceLookup;
import com._1c.g5.v8.dt.platform.services.core.infobases.sync.IInfobaseSynchronizationManager;
import com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState;
import com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseSynchronizationState;
import com._1c.g5.v8.dt.platform.services.model.InfobaseReference;
import com.codepilot1c.core.edt.metadata.EdtMetadataGateway;
import com.codepilot1c.core.edt.runtime.EdtRuntimeGateway;
import com.codepilot1c.core.edt.runtime.EdtRuntimeService;

/**
 * Native EDT implementation of {@link EdtInfobaseQueueService.Gateway}.
 * Reads and mutates EDT's internal {@code ISynchronizationDataStore} ({@code urisToLoad})
 * through the live {@link IInfobaseSynchronizationManager} OSGi service and resolves files
 * using EDT's own {@code ExportableObjectExtractor} and {@code InfobaseWorkspaceSynchronizer}.
 */
public final class NativeInfobaseQueueGateway implements EdtInfobaseQueueService.Gateway {

    private static final String APPLICATIONS_VIEW_ID = "com.e1c.g5.dt.applications.ui.view"; //$NON-NLS-1$
    private static final String UNRESOLVED_URI_PREFIX = "unresolved:/"; //$NON-NLS-1$
    private static final Set<String> DELETED_PARENT_SEGMENTS = Set.of("Command", "Form", "Template"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$

    private final EdtRuntimeGateway runtimeGateway;
    private final EdtRuntimeService runtimeService;
    private final EdtMetadataGateway metadataGateway;

    public NativeInfobaseQueueGateway() {
        this(new EdtRuntimeGateway(), new EdtRuntimeService(), new EdtMetadataGateway());
    }

    public NativeInfobaseQueueGateway(
            EdtRuntimeGateway runtimeGateway,
            EdtRuntimeService runtimeService,
            EdtMetadataGateway metadataGateway) {
        this.runtimeGateway = Objects.requireNonNull(runtimeGateway, "runtimeGateway"); //$NON-NLS-1$
        this.runtimeService = Objects.requireNonNull(runtimeService, "runtimeService"); //$NON-NLS-1$
        this.metadataGateway = Objects.requireNonNull(metadataGateway, "metadataGateway"); //$NON-NLS-1$
    }

    @Override
    public EdtInfobaseQueueService.QueueSnapshot inspect(String projectName, String baseUuid) throws Exception {
        IProject project = requireProject(projectName);
        InfobaseReference infobase = resolveInfobase(projectName, baseUuid);
        IInfobaseSynchronizationManager syncManager = requireSyncManager();

        String strategyId = Objects.toString(syncManager.getStrategyId(project), ""); //$NON-NLS-1$
        InfobaseSynchronizationState syncState = syncManager.getSynchronizationState(project, infobase);
        InfobaseEqualityState eqState = syncManager.getEqualityState(project, infobase);

        List<EdtInfobaseQueueService.QueueItem> items = List.of();
        Object strategy = findStrategy(syncManager, project);
        if (strategy != null && isStrategyConnected(strategy, infobase)) {
            Object store = invokeMethod(strategy, "getStore", new Class<?>[] { InfobaseReference.class }, infobase); //$NON-NLS-1$
            if (store != null) {
                @SuppressWarnings("unchecked")
                Collection<URI> uris = (Collection<URI>) invokeMethod(store, "getUrisToLoad", new Class<?>[0]); //$NON-NLS-1$
                items = buildQueueItems(syncManager, uris);
            }
        }

        return new EdtInfobaseQueueService.QueueSnapshot(
                project.getName(),
                Objects.toString(infobase.getUuid(), ""), //$NON-NLS-1$
                Objects.toString(infobase.getName(), ""), //$NON-NLS-1$
                syncState == null ? EdtInfobaseQueueService.STATE_NOT_CONNECTED : syncState.name(),
                eqState == null ? "NOT_EQUAL" : eqState.name(), //$NON-NLS-1$
                strategyId,
                items);
    }

    @Override
    public void refreshFiles(String projectName, List<String> normalizedPaths) throws Exception {
        IProject project = requireProject(projectName);
        NullProgressMonitor monitor = new NullProgressMonitor();
        for (String relativePath : normalizedPaths) {
            IFile file = project.getFile(Path.fromPortableString(relativePath));
            if (file.exists()) {
                file.refreshLocal(IResource.DEPTH_ZERO, monitor);
            } else {
                IContainer parent = file.getParent();
                while (parent != null && !parent.exists() && !(parent instanceof IProject)) {
                    parent = parent.getParent();
                }
                if (parent != null) {
                    parent.refreshLocal(IResource.DEPTH_INFINITE, monitor);
                }
            }
        }
        InfobaseSourceBarrier.await(project, monitor);
    }

    @Override
    public List<EdtInfobaseQueueService.FileResolution> resolveFiles(
            String projectName, List<String> normalizedPaths, boolean forAdd, boolean deleted) throws Exception {
        IProject project = requireProject(projectName);
        IBmModel bmModel = requireBmModel(project);
        IInfobaseSynchronizationManager syncManager = requireSyncManager();
        Object workspaceSynchronizer = requireField(syncManager, "workspaceSynchronizer"); //$NON-NLS-1$
        Object extractor = requireField(workspaceSynchronizer, "exportableObjectExtractor"); //$NON-NLS-1$

        List<EdtInfobaseQueueService.FileResolution> results = new ArrayList<>(normalizedPaths.size());
        for (String normalizedPath : normalizedPaths) {
            IFile file = project.getFile(Path.fromPortableString(normalizedPath));
            boolean exists = file.exists();
            Set<String> resolvedUris = new LinkedHashSet<>();
            String reason = null;

            EObject exportable = null;
            if (!deleted) {
                exportable = extractExportableObject(extractor, file, bmModel);
            }

            if (exportable != null) {
                if (forAdd) {
                    @SuppressWarnings("unchecked")
                    Set<URI> collected = (Set<URI>) invokeMethod(
                            workspaceSynchronizer,
                            "collectUpdates", //$NON-NLS-1$
                            new Class<?>[] { EObject.class, IBmModel.class },
                            exportable,
                            bmModel);
                    if (collected != null) {
                        for (URI uri : collected) {
                            if (uri != null) {
                                resolvedUris.add(uri.toString());
                            }
                        }
                    }
                    Object forced = invokeMethod(
                            workspaceSynchronizer,
                            "isForcedUuidUpdatePossible", //$NON-NLS-1$
                            new Class<?>[] { EObject.class },
                            exportable);
                    if (Boolean.TRUE.equals(forced)) {
                        URI configUri = BmUriUtil.createTopBmObjectUri(
                                bmModel.getEngine().getId(), "Configuration"); //$NON-NLS-1$
                        resolvedUris.add(configUri.toString());
                    }
                } else {
                    URI primary = EcoreUtil.getURI(exportable);
                    if (primary != null) {
                        resolvedUris.add(primary.toString());
                    }
                }
            } else {
                // Deleted file or non-BM file: attempt EDT's deleted-file FQN fallback.
                if (deleted || !exists) {
                    URI fallback = resolveDeletedFileUri(
                            project, bmModel, workspaceSynchronizer, file, forAdd);
                    if (fallback != null) {
                        resolvedUris.add(fallback.toString());
                    } else {
                        reason = exists ? "not_exportable_file" : "file_not_found_and_no_fqn"; //$NON-NLS-1$ //$NON-NLS-2$
                    }
                } else {
                    reason = "not_exportable_file"; //$NON-NLS-1$
                }
            }

            results.add(new EdtInfobaseQueueService.FileResolution(
                    normalizedPath,
                    normalizedPath,
                    exists,
                    List.copyOf(resolvedUris),
                    reason));
        }
        return results;
    }

    @Override
    public void addUris(String projectName, String baseUuid, Collection<String> uris) throws Exception {
        if (uris == null || uris.isEmpty()) {
            return;
        }
        IProject project = requireProject(projectName);
        InfobaseReference infobase = resolveInfobase(projectName, baseUuid);
        IInfobaseSynchronizationManager syncManager = requireSyncManager();
        Object strategy = requireConnectedStrategy(syncManager, project, infobase);

        List<URI> emfUris = toEmfUris(uris);
        invokeMethod(
                strategy,
                "addObjectsUriToLoad", //$NON-NLS-1$
                new Class<?>[] { InfobaseReference.class, Collection.class },
                infobase,
                emfUris);
        notifyEqualityState(strategy, infobase);
    }

    @Override
    public void removeUris(String projectName, String baseUuid, Collection<String> uris) throws Exception {
        if (uris == null || uris.isEmpty()) {
            return;
        }
        IProject project = requireProject(projectName);
        InfobaseReference infobase = resolveInfobase(projectName, baseUuid);
        IInfobaseSynchronizationManager syncManager = requireSyncManager();
        Object strategy = requireConnectedStrategy(syncManager, project, infobase);

        Object store = invokeMethod(strategy, "getStore", new Class<?>[] { InfobaseReference.class }, infobase); //$NON-NLS-1$
        if (store == null) {
            throw new IllegalStateException("EDT synchronization data store unavailable for " + infobase.getUuid()); //$NON-NLS-1$
        }
        List<URI> emfUris = toEmfUris(uris);
        invokeMethod(
                store,
                "removeUrisToLoad", //$NON-NLS-1$
                new Class<?>[] { Collection.class, long.class },
                emfUris,
                Long.MAX_VALUE);
        notifyEqualityState(strategy, infobase);
    }

    @Override
    public void clearUris(String projectName, String baseUuid) throws Exception {
        IProject project = requireProject(projectName);
        InfobaseReference infobase = resolveInfobase(projectName, baseUuid);
        IInfobaseSynchronizationManager syncManager = requireSyncManager();
        Object strategy = requireConnectedStrategy(syncManager, project, infobase);

        Object store = invokeMethod(strategy, "getStore", new Class<?>[] { InfobaseReference.class }, infobase); //$NON-NLS-1$
        if (store == null) {
            throw new IllegalStateException("EDT synchronization data store unavailable for " + infobase.getUuid()); //$NON-NLS-1$
        }
        invokeMethod(
                store,
                "clearUrisToLoad", //$NON-NLS-1$
                new Class<?>[] { long.class },
                Long.MAX_VALUE);
        notifyEqualityState(strategy, infobase);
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

    private List<EdtInfobaseQueueService.QueueItem> buildQueueItems(
            IInfobaseSynchronizationManager syncManager, Collection<URI> uris) {
        if (uris == null || uris.isEmpty()) {
            return List.of();
        }
        IResourceLookup resourceLookup = findResourceLookup(syncManager);
        List<EdtInfobaseQueueService.QueueItem> items = new ArrayList<>(uris.size());
        for (URI uri : uris) {
            if (uri == null) {
                continue;
            }
            String uriStr = uri.toString();
            String fqn = extractFqnFromUri(uri);
            String path = ""; //$NON-NLS-1$
            if (resourceLookup != null) {
                try {
                    IFile file = resourceLookup.getPlatformResource(uri);
                    if (file != null && file.getProjectRelativePath() != null) {
                        path = file.getProjectRelativePath().toPortableString();
                    }
                } catch (RuntimeException ignored) {
                    // Best-effort lookup; unresolved/deleted URIs may have no platform resource.
                }
            }
            items.add(new EdtInfobaseQueueService.QueueItem(uriStr, fqn, path));
        }
        items.sort(Comparator.comparing(EdtInfobaseQueueService.QueueItem::uri));
        return List.copyOf(items);
    }

    static String extractFqnFromUri(URI uri) {
        if (uri == null) {
            return ""; //$NON-NLS-1$
        }
        if (BmUriUtil.isBmUri(uri)) {
            String fqn = BmUriUtil.extractTopObjectFqn(uri);
            return fqn == null ? "" : fqn; //$NON-NLS-1$
        }
        String raw = uri.toString();
        if (raw.startsWith(UNRESOLVED_URI_PREFIX)) {
            int slash = raw.indexOf('/', UNRESOLVED_URI_PREFIX.length());
            if (slash >= 0 && slash + 1 < raw.length()) {
                return raw.substring(slash + 1);
            }
        }
        return ""; //$NON-NLS-1$
    }

    private static URI resolveDeletedFileUri(
            IProject project,
            IBmModel bmModel,
            Object workspaceSynchronizer,
            IFile file,
            boolean forAdd) throws Exception {
        Object converter = getFieldOrNull(workspaceSynchronizer, "qualifiedNameFilePathConverter"); //$NON-NLS-1$
        if (converter == null) {
            return null;
        }
        Object qname = invokeMethod(converter, "getFqn", new Class<?>[] { IFile.class }, file); //$NON-NLS-1$
        if (qname == null) {
            return null;
        }
        int segmentCount = (Integer) invokeMethod(qname, "getSegmentCount", new Class<?>[0]); //$NON-NLS-1$
        String lastSegment = (String) invokeMethod(qname, "getLastSegment", new Class<?>[0]); //$NON-NLS-1$
        if (segmentCount >= 4 && DELETED_PARENT_SEGMENTS.contains(lastSegment)) {
            Object parent = invokeMethod(qname, "skipLast", new Class<?>[] { int.class }, 1); //$NON-NLS-1$
            if (parent != null) {
                return URI.createURI(UNRESOLVED_URI_PREFIX + project.getName() + "/" + parent.toString()); //$NON-NLS-1$
            }
        }
        if (!forAdd && segmentCount >= 2) {
            return BmUriUtil.createTopBmObjectUri(bmModel.getEngine().getId(), qname.toString());
        }
        return null;
    }

    private static EObject extractExportableObject(Object extractor, IFile file, IBmModel bmModel) throws Exception {
        Object result = invokeMethod(
                extractor,
                "extractExportableObject", //$NON-NLS-1$
                new Class<?>[] { IFile.class, IBmModel.class },
                file,
                bmModel);
        return result instanceof EObject eo ? eo : null;
    }

    private static void notifyEqualityState(Object strategy, InfobaseReference infobase) throws Exception {
        Object eqState = invokeMethod(
                strategy, "getEqualityState", new Class<?>[] { InfobaseReference.class }, infobase); //$NON-NLS-1$
        if (eqState instanceof InfobaseEqualityState state) {
            invokeMethod(
                    strategy,
                    "changeEqualityState", //$NON-NLS-1$
                    new Class<?>[] { InfobaseReference.class, InfobaseEqualityState.class },
                    infobase,
                    state);
        }
    }

    private static Object requireConnectedStrategy(
            IInfobaseSynchronizationManager syncManager, IProject project, InfobaseReference infobase)
            throws Exception {
        Object strategy = findStrategy(syncManager, project);
        if (strategy == null || !isStrategyConnected(strategy, infobase)) {
            throw new IllegalStateException(
                    "INFOBASE_NOT_CONNECTED: infobase " + infobase.getUuid() + " is not connected"); //$NON-NLS-1$ //$NON-NLS-2$
        }
        return strategy;
    }

    private static Object findStrategy(IInfobaseSynchronizationManager syncManager, IProject project) throws Exception {
        Object mapObj = requireField(syncManager, "synchronizations"); //$NON-NLS-1$
        if (!(mapObj instanceof Map<?, ?> synchronizations)) {
            throw new IllegalStateException("Unexpected EDT synchronizations map type"); //$NON-NLS-1$
        }
        Object sync = synchronizations.get(project);
        if (sync == null) {
            return null;
        }
        return invokeMethod(sync, "getStrategy", new Class<?>[0]); //$NON-NLS-1$
    }

    private static boolean isStrategyConnected(Object strategy, InfobaseReference infobase) throws Exception {
        Object result = invokeMethod(
                strategy, "isConnected", new Class<?>[] { InfobaseReference.class }, infobase); //$NON-NLS-1$
        return Boolean.TRUE.equals(result);
    }

    private static IResourceLookup findResourceLookup(IInfobaseSynchronizationManager syncManager) {
        try {
            Object ws = getFieldOrNull(syncManager, "workspaceSynchronizer"); //$NON-NLS-1$
            if (ws == null) {
                return null;
            }
            Object lookup = getFieldOrNull(ws, "resourceLookup"); //$NON-NLS-1$
            return lookup instanceof IResourceLookup rl ? rl : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private IProject requireProject(String projectName) {
        IProject project = runtimeGateway.resolveProject(projectName);
        if (project == null || !project.isAccessible()) {
            throw new IllegalArgumentException("Open EDT project required: " + projectName); //$NON-NLS-1$
        }
        return project;
    }

    private IBmModel requireBmModel(IProject project) {
        IBmModel model = metadataGateway.getBmModelManager().getModel(project);
        if (model == null || model.isDisposed()) {
            throw new IllegalStateException("EDT BM model unavailable for project: " + project.getName()); //$NON-NLS-1$
        }
        return model;
    }

    private InfobaseReference resolveInfobase(String projectName, String baseUuid) {
        if (baseUuid == null || baseUuid.isBlank()) {
            return runtimeService.resolveDefaultInfobase(projectName);
        }
        UUID uuid = UUID.fromString(baseUuid);
        return runtimeGateway.getInfobaseManager()
                .findInfobaseByUuid(uuid)
                .orElseThrow(() -> new IllegalArgumentException("Registered EDT infobase not found: " + baseUuid)); //$NON-NLS-1$
    }

    private IInfobaseSynchronizationManager requireSyncManager() {
        Object raw = runtimeGateway.getInfobaseSynchronizationManager();
        if (raw instanceof IInfobaseSynchronizationManager manager) {
            return manager;
        }
        throw new IllegalStateException("EDT IInfobaseSynchronizationManager service unavailable"); //$NON-NLS-1$
    }

    private static List<URI> toEmfUris(Collection<String> uris) {
        List<URI> result = new ArrayList<>(uris.size());
        for (String raw : uris) {
            result.add(URI.createURI(raw));
        }
        return result;
    }

    private static Object requireField(Object target, String name) throws Exception {
        Object value = getFieldOrNull(target, name);
        if (value == null) {
            throw new IllegalStateException(
                    "EDT internal field '" + name + "' is null or unavailable on " + target.getClass().getName()); //$NON-NLS-1$ //$NON-NLS-2$
        }
        return value;
    }

    private static Object getFieldOrNull(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                // Walk superclass hierarchy.
            }
        }
        throw new NoSuchFieldException(target.getClass().getName() + "." + name); //$NON-NLS-1$
    }

    private static Object invokeMethod(Object target, String name, Class<?>[] paramTypes, Object... args)
            throws Exception {
        Method method = findMethod(target.getClass(), name, paramTypes);
        if (method == null) {
            throw new NoSuchMethodException(target.getClass().getName() + "." + name); //$NON-NLS-1$
        }
        method.setAccessible(true);
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception cause) {
                throw cause;
            }
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("EDT method invocation failed: " + name, e); //$NON-NLS-1$
        }
    }

    private static Method findMethod(Class<?> startType, String name, Class<?>[] paramTypes) {
        for (Class<?> type = startType; type != null; type = type.getSuperclass()) {
            try {
                return type.getDeclaredMethod(name, paramTypes);
            } catch (NoSuchMethodException ignored) {
                // Walk superclass hierarchy.
            }
        }
        for (Class<?> iface : collectInterfaces(startType)) {
            try {
                return iface.getMethod(name, paramTypes);
            } catch (NoSuchMethodException ignored) {
                // Continue interface search.
            }
        }
        return null;
    }

    private static Set<Class<?>> collectInterfaces(Class<?> startType) {
        Set<Class<?>> result = new LinkedHashSet<>();
        for (Class<?> type = startType; type != null; type = type.getSuperclass()) {
            for (Class<?> iface : type.getInterfaces()) {
                collectInterfacesRecursive(iface, result);
            }
        }
        return result;
    }

    private static void collectInterfacesRecursive(Class<?> iface, Set<Class<?>> result) {
        if (result.add(iface)) {
            for (Class<?> parent : iface.getInterfaces()) {
                collectInterfacesRecursive(parent, result);
            }
        }
    }
}

package com.codepilot1c.core.edt.runtime;
import org.junit.Test;
import static org.junit.Assert.*;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.eclipse.core.resources.IProject;
import com._1c.g5.v8.dt.platform.services.core.infobases.*;
import com._1c.g5.v8.dt.platform.services.model.InfobaseReference;
public class EdtInfobaseContextTest {
    @Test public void associationAndDefaultUseTheCurrentBranchAndRetryDoesNotAssociateAgain() {
        var branch=InfobaseAssociationContext.of("refs/heads/codex/fixture");
        IProject project=(IProject)Proxy.newProxyInstance(IProject.class.getClassLoader(),new Class<?>[]{IProject.class},(p,m,a)->m.getName().equals("getName")?"Fixture":null);
        InfobaseReference reference=(InfobaseReference)Proxy.newProxyInstance(InfobaseReference.class.getClassLoader(),new Class<?>[]{InfobaseReference.class},(p,m,a)->m.getName().equals("getName")?"FixtureBase":null);
        List<InfobaseReference> bases=new ArrayList<>();AtomicInteger associated=new AtomicInteger(),defaults=new AtomicInteger();
        IInfobaseAssociation association=new IInfobaseAssociation(){public IProject getProject(){return project;}public Collection<InfobaseReference> getInfobases(){return bases;}public InfobaseReference getDefaultInfobase(){return null;}};
        IInfobaseAssociationManager manager=(IInfobaseAssociationManager)Proxy.newProxyInstance(IInfobaseAssociationManager.class.getClassLoader(),new Class<?>[]{IInfobaseAssociationManager.class},(p,m,a)->{
            if(m.getName().equals("getAssociation")){assertEquals(2,a.length);assertEquals(branch,a[1]);return Optional.of(association);}
            if(m.getName().equals("associate")){assertEquals(branch,((InfobaseAssociationSettings)a[2]).getContext());bases.add(reference);associated.incrementAndGet();return null;}
            if(m.getName().equals("setDefaultInfobase")){assertEquals(branch,a[2]);defaults.incrementAndGet();return null;}
            return null;
        });
        EdtRuntimeGateway gateway=new EdtRuntimeGateway(){@Override public IInfobaseAssociationManager getInfobaseAssociationManager(){return manager;}};
        EdtInfobaseConnectService service=new EdtInfobaseConnectService(gateway){@Override protected InfobaseAssociationContext currentContext(IProject value){assertSame(project,value);return branch;}};
        assertTrue(service.associate(project,reference,true));assertTrue(service.associate(project,reference,true));assertEquals(1,associated.get());assertEquals(2,defaults.get());
    }
    @Test public void runtimeResolvesTheDefaultBaseInTheSameBranchAsConnection() {
        var branch=InfobaseAssociationContext.of("refs/heads/codex/runtime-fixture");
        IProject project=(IProject)Proxy.newProxyInstance(IProject.class.getClassLoader(),new Class<?>[]{IProject.class},(p,m,a)->m.getName().equals("exists")?true:m.getName().equals("getName")?"Fixture":null);
        InfobaseReference reference=(InfobaseReference)Proxy.newProxyInstance(InfobaseReference.class.getClassLoader(),new Class<?>[]{InfobaseReference.class},(p,m,a)->null);
        IInfobaseAssociation association=new IInfobaseAssociation(){public IProject getProject(){return project;}public Collection<InfobaseReference> getInfobases(){return List.of(reference);}public InfobaseReference getDefaultInfobase(){return reference;}};
        IInfobaseAssociationManager manager=(IInfobaseAssociationManager)Proxy.newProxyInstance(IInfobaseAssociationManager.class.getClassLoader(),new Class<?>[]{IInfobaseAssociationManager.class},(p,m,a)->{
            if(m.getName().equals("getAssociation")){assertEquals(2,a.length);assertEquals(branch,a[1]);return Optional.of(association);}return null;
        });
        EdtRuntimeGateway gateway=new EdtRuntimeGateway(){@Override public IProject resolveProject(String name){return project;}@Override public IInfobaseAssociationManager getInfobaseAssociationManager(){return manager;}};
        EdtRuntimeService runtime=new EdtRuntimeService(gateway){@Override protected InfobaseAssociationContext currentContext(IProject value){assertSame(project,value);return branch;}};
        assertSame(reference,runtime.resolveDefaultInfobase("Fixture"));
    }
    @Test public void developmentReconnectDoesNotTrustTheProjectContainerFlag()throws Exception {
        var type=com._1c.g5.v8.dt.platform.services.core.infobases.sync.IInfobaseSynchronizationManager.class;
        AtomicInteger connects=new AtomicInteger();AtomicBoolean equal=new AtomicBoolean();
        var manager=(com._1c.g5.v8.dt.platform.services.core.infobases.sync.IInfobaseSynchronizationManager)Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(p,m,a)->{
            if(m.getName().equals("isConnected"))return true;
            if(m.getName().equals("getEqualityState"))return equal.get()?com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState.EQUAL:com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState.NOT_EQUAL;
            if(m.getName().equals("connectInfobase")){connects.incrementAndGet();return null;}return null;
        });
        EdtRuntimeService.ensureDevelopmentConnection(manager,null,null,new org.eclipse.core.runtime.NullProgressMonitor());assertEquals(1,connects.get());
        equal.set(true);EdtRuntimeService.ensureDevelopmentConnection(manager,null,null,new org.eclipse.core.runtime.NullProgressMonitor());assertEquals(1,connects.get());
    }

    @Test public void connectedDirtyBaseOnlyIgnoresTheExactNativeDuplicateGuard()throws Exception {
        var type=com._1c.g5.v8.dt.platform.services.core.infobases.sync.IInfobaseSynchronizationManager.class;
        InfobaseReference base=(InfobaseReference)Proxy.newProxyInstance(InfobaseReference.class.getClassLoader(),new Class<?>[]{InfobaseReference.class},(p,m,a)->m.getName().equals("getName")?"Fixture":null);
        var duplicate=new IllegalArgumentException("Infobase Fixture is already connected");duplicate.setStackTrace(new StackTraceElement[]{new StackTraceElement("com._1c.g5.v8.dt.internal.platform.services.core.infobases.sync.strategies.AbstractSynchronizationStrategy","infobaseConnected","AbstractSynchronizationStrategy.java",100)});
        AtomicReference<RuntimeException> failure=new AtomicReference<>(duplicate);AtomicInteger attempted=new AtomicInteger();
        var manager=(com._1c.g5.v8.dt.platform.services.core.infobases.sync.IInfobaseSynchronizationManager)Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(p,m,a)->{
            if(m.getName().equals("getEqualityState"))return com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState.NOT_EQUAL;
            if(m.getName().equals("connectInfobase")){attempted.incrementAndGet();throw failure.get();}return null;
        });
        EdtRuntimeService.ensureDevelopmentConnection(manager,null,base,new org.eclipse.core.runtime.NullProgressMonitor());assertEquals(1,attempted.get());
        assertEquals(com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState.NOT_EQUAL,manager.getEqualityState(null,base));
        failure.set(new IllegalArgumentException("Infobase Fixture is already connected"));assertThrows(IllegalArgumentException.class,()->EdtRuntimeService.ensureDevelopmentConnection(manager,null,base,new org.eclipse.core.runtime.NullProgressMonitor()));
        failure.set(new IllegalStateException("Access denied"));assertThrows(IllegalStateException.class,()->EdtRuntimeService.ensureDevelopmentConnection(manager,null,base,new org.eclipse.core.runtime.NullProgressMonitor()));
    }

    @Test public void synchronizationStateFallsBackToSynchronizationStateWhenIsConnectedIsAbsent() throws Exception {
        var type=com._1c.g5.v8.dt.platform.services.core.infobases.sync.IInfobaseSynchronizationManager.class;
        UUID baseId=UUID.randomUUID();
        IProject project=(IProject)Proxy.newProxyInstance(IProject.class.getClassLoader(),new Class<?>[]{IProject.class},(p,m,a)->m.getName().equals("exists")?true:m.getName().equals("getName")?"Fixture":null);
        InfobaseReference reference=(InfobaseReference)Proxy.newProxyInstance(InfobaseReference.class.getClassLoader(),new Class<?>[]{InfobaseReference.class},(p,m,a)->m.getName().equals("getName")?"FixtureBase":m.getName().equals("getUuid")?baseId:null);
        var syncState=new AtomicReference<>(com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseSynchronizationState.NOT_CONNECTED);
        var equalityState=new AtomicReference<>(com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState.NOT_EQUAL);
        var syncManager=(com._1c.g5.v8.dt.platform.services.core.infobases.sync.IInfobaseSynchronizationManager)Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(p,m,a)->{
            if(m.getName().equals("getEqualityState"))return equalityState.get();
            if(m.getName().equals("getSynchronizationState"))return syncState.get();
            return null;
        });
        EdtRuntimeGateway gateway=new EdtRuntimeGateway(){
            @Override public IProject resolveProject(String name){return project;}
            @Override public Object getInfobaseSynchronizationManager(){return syncManager;}
        };
        EdtRuntimeService runtime=new EdtRuntimeService(gateway){
            @Override public InfobaseReference resolveDefaultInfobase(String name){return reference;}
        };
        var disconnected=runtime.synchronizationState("Fixture");
        assertEquals(false,disconnected.get("connected"));
        assertEquals("NOT_EQUAL",disconnected.get("equality"));
        assertEquals(false,disconnected.get("configuration_synchronized"));
        assertEquals(baseId.toString(),disconnected.get("uuid"));

        syncState.set(com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseSynchronizationState.UNSYNCHRONIZED);
        var unsynced=runtime.synchronizationState("Fixture");
        assertEquals(true,unsynced.get("connected"));
        assertEquals("NOT_EQUAL",unsynced.get("equality"));
        assertEquals(false,unsynced.get("configuration_synchronized"));

        syncState.set(com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseSynchronizationState.SYNCHRONIZED);
        equalityState.set(com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState.EQUAL);
        var synced=runtime.synchronizationState("Fixture");
        assertEquals(true,synced.get("connected"));
        assertEquals("EQUAL",synced.get("equality"));
        assertEquals(true,synced.get("configuration_synchronized"));
    }

    @Test public void synchronizationStateUsesIsConnectedWhenAvailable() throws Exception {
        UUID baseId=UUID.randomUUID();
        IProject project=(IProject)Proxy.newProxyInstance(IProject.class.getClassLoader(),new Class<?>[]{IProject.class},(p,m,a)->m.getName().equals("exists")?true:m.getName().equals("getName")?"Fixture":null);
        InfobaseReference reference=(InfobaseReference)Proxy.newProxyInstance(InfobaseReference.class.getClassLoader(),new Class<?>[]{InfobaseReference.class},(p,m,a)->m.getName().equals("getName")?"FixtureBase":m.getName().equals("getUuid")?baseId:null);
        AtomicBoolean connected=new AtomicBoolean(true);
        Object managerWithIsConnected=new Object(){
            @SuppressWarnings("unused") public Object getEqualityState(IProject p,InfobaseReference b){return com._1c.g5.v8.dt.platform.services.core.infobases.sync.InfobaseEqualityState.EQUAL;}
            @SuppressWarnings("unused") public boolean isConnected(IProject p,InfobaseReference b){return connected.get();}
        };
        EdtRuntimeGateway gateway=new EdtRuntimeGateway(){
            @Override public IProject resolveProject(String name){return project;}
            @Override public Object getInfobaseSynchronizationManager(){return managerWithIsConnected;}
        };
        EdtRuntimeService runtime=new EdtRuntimeService(gateway){
            @Override public InfobaseReference resolveDefaultInfobase(String name){return reference;}
        };
        assertEquals(true,runtime.synchronizationState("Fixture").get("connected"));
        connected.set(false);
        assertEquals(false,runtime.synchronizationState("Fixture").get("connected"));
    }

}

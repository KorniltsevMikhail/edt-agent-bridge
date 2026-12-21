// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.core.edt.compare;

import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import com._1c.g5.v8.dt.compare.core.*;
import com._1c.g5.v8.dt.compare.model.*;
import com._1c.g5.v8.dt.compare.merge.*;
import org.eclipse.core.runtime.*;

/** Guarded adapter for EDT 28: same participant indexes preserve native EClass caches.
 * All unrelated behavior is delegated. Actual writes are native postponed operations.
 */
public final class SpreadsheetMergeBridge {
    private static final Map<IComparisonSession,Map<Long,Saved>> SAVED=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<IComparisonSession,Set<Long>> DIRTY=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<IComparisonSession,Set<Long>> CANDIDATES=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<IComparisonParticipant,IComparisonParticipant> WRAPPED=new IdentityHashMap<>();
    private static List<IComparisonParticipant> participants;
    private static String failure;
    record Saved(String resultHash,Map<String,String> sides) {}
    private SpreadsheetMergeBridge() {}
    public static synchronized void install() {
        throw new UnsupportedOperationException("Spreadsheet merge integration requires EDT 2026.1");
    }
    public static synchronized void shutdown() {
        if(participants!=null)for(int i=0;i<participants.size();i++){var original=WRAPPED.get(participants.get(i));if(original!=null)participants.set(i,original);}
        participants=null;WRAPPED.clear();SAVED.clear();DIRTY.clear();CANDIDATES.clear();SpreadsheetMergeSemantics.clear();
    }
    public static boolean supports(ComparisonNode node) {
        if(!(node instanceof SolidResourceComparisonNode n))return false;
        return "SpreadsheetDocument".equals(n.getMainQualifyingType()) && "SpreadsheetDocument".equals(n.getOtherQualifyingType())
            && n.getMainSymlink()!=null && n.getOtherSymlink()!=null;
    }
    public static void dirty(IComparisonSession session,long id,boolean value) {
        synchronized(DIRTY){var ids=DIRTY.computeIfAbsent(session,s->new HashSet<>());if(value)ids.add(id);else ids.remove(id);if(ids.isEmpty())DIRTY.remove(session);}
    }
    public static boolean dirty(IComparisonSession session){synchronized(DIRTY){return DIRTY.containsKey(session);}}
    public static Map<String,String> fingerprints(IComparisonSession session,SolidResourceComparisonNode node) {
        throw new UnsupportedOperationException("Spreadsheet merge requires EDT 2026.1");
    }
    public static String read(IComparisonSession session,SolidResourceComparisonNode node,ComparisonSide side) {
        throw new UnsupportedOperationException("Spreadsheet merge requires EDT 2026.1");
    }
    public static void remember(IComparisonSession session,SolidResourceComparisonNode node,String xml) {
        synchronized(SAVED){SAVED.computeIfAbsent(session,s->new HashMap<>()).put(node.bmGetId(),new Saved(EdtComparisonService.hash(xml),fingerprints(session,node)));}
    }
    private static void validate(IComparisonSession session,SolidResourceComparisonNode node) {
        throw new UnsupportedOperationException("Spreadsheet merge requires EDT 2026.1");
    }
    static void track(IComparisonSession session,ComparisonNode node) {
        synchronized(CANDIDATES){CANDIDATES.computeIfAbsent(session,s->new HashSet<>()).add(node.bmGetId());}
    }
    /** Address only registered spreadsheet nodes. Native Team merges can contain millions of unrelated rows. */
    static void validateChanged(IComparisonSession session,ComparisonContext context,ComparisonNode root,List<MergeValidationProblem> problems) {
        var ids=new LinkedHashSet<Long>();
        synchronized(SAVED){ids.addAll(SAVED.getOrDefault(session,Map.of()).keySet());}
        synchronized(CANDIDATES){ids.addAll(CANDIDATES.getOrDefault(session,Set.of()));}
        for(long id:ids) {
            if(id<0)continue;
            ComparisonNode next;
            try{next=session.getNode(context,id);}
            catch(RuntimeException e){
                // A vanished guarded result cannot silently become trusted.
                boolean guarded;
                synchronized(SAVED){guarded=SAVED.getOrDefault(session,Map.of()).containsKey(id);}
                synchronized(CANDIDATES){guarded|=CANDIDATES.getOrDefault(session,Set.of()).contains(id);}
                if(guarded)problems.add(new MergeValidationProblem(root,"Spreadsheet result is unavailable: reopen the comparison"));
                continue;
            }
            if(supports(next) && next.getMergeSettings().isMustBeMerged() && next.getMergeSettings().getMergeRule()==MergeRule.CUSTOM_MERGE)
                try{validate(session,(SolidResourceComparisonNode)next);}catch(RuntimeException e){problems.add(new MergeValidationProblem(next,e.getMessage()));}
        }
    }
    private static Class<?>[] participantInterfaces(IComparisonParticipant original) {
        var types=new LinkedHashSet<Class<?>>();types.add(IComparisonParticipant.class);
        for(Class<?> type=original.getClass();type!=null;type=type.getSuperclass())for(Class<?> i:type.getInterfaces())
            if(java.lang.reflect.Modifier.isPublic(i.getModifiers()))types.add(i);
        return types.toArray(Class<?>[]::new);
    }
    public static synchronized boolean installed(){return participants!=null;}
    private static Object dispatch(IComparisonParticipant original,Method method,Object[] args)throws Throwable {
        try{return method.invoke(original,args);}catch(InvocationTargetException e){throw e.getCause();}
    }
}

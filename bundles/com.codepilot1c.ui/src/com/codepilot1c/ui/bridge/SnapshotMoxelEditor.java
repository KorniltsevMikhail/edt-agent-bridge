// SPDX-License-Identifier: AGPL-3.0-only
package com.codepilot1c.ui.bridge;
import java.util.*;
import java.util.function.*;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.ui.*;
import com._1c.g5.v8.dt.moxel.ui.editor.*;

/** Disabled in EDT 2025.1 build (requires EDT 2026.1 IPresentationService). */
public final class SnapshotMoxelEditor extends MoxelEditor {
    private final Runnable save;
    private final BooleanSupplier dirty;
    public void setEditingStateListener(Runnable listener){}
    public interface OverlayPainter {void paint(ViewPort viewport,org.eclipse.swt.graphics.GC gc,org.eclipse.swt.graphics.Rectangle area);}
    public void setOverlay(OverlayPainter painter){}
    public SnapshotMoxelEditor(Runnable save,BooleanSupplier dirty){this.save=save;this.dirty=dirty;}
    @Override public void init(IEditorSite site,IEditorInput input)throws PartInitException {
        throw new PartInitException("Spreadsheet merge editor requires EDT 2026.1");
    }
    @Override public void createPartControl(Composite parent) {
        throw new UnsupportedOperationException("Spreadsheet merge editor requires EDT 2026.1");
    }
    public boolean hasUnsafeClipboardSelection() { return false; }
    @Override public boolean isDirty(){return dirty.getAsBoolean();}
    @Override public void doSave(IProgressMonitor monitor){save.run();}
}

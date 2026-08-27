package me.bocheng.gadgetlab.root;

import android.os.Bundle;
import android.os.IBinder;

interface IGadgetDiagnosticsService {
    Bundle collectDiagnostics();
    Bundle readConfiguration();
    Bundle applyConfiguration(in Bundle request);
    Bundle setUdcBinding(in Bundle request);
    IBinder getFileSystemService();
}

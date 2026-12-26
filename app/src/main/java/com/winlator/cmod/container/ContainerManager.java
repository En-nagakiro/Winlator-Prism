package com.winlator.cmod.container;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.winlator.cmod.R;
import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.Callback;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.MSLink;
import com.winlator.cmod.core.OnExtractFileListener;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.xenvironment.ImageFs;

import java.util.Arrays;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.Executors;

public class ContainerManager {
    private final ArrayList<Container> containers = new ArrayList<>();
    private int maxContainerId = 0;
    private final File homeDir;
    private final Context context;

    private boolean isInitialized = false; // New flag to track initialization

    public ContainerManager(Context context) {
        this.context = context;
        File rootDir = ImageFs.find(context).getRootDir();
        homeDir = new File(rootDir, "home");
        loadContainers();
        isInitialized = true;
    }

    // Check if the ContainerManager is fully initialized
    public boolean isInitialized() {
        return isInitialized;
    }

    public ArrayList<Container> getContainers() {
        return containers;
    }

    // Load containers from the home directory
    private void loadContainers() {
        containers.clear();
        maxContainerId = 0;

        File[] files = homeDir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (!file.isDirectory() || !file.getName().startsWith(ImageFs.USER + "-")) continue;
            try {
                int id = Integer.parseInt(file.getName().replace(ImageFs.USER + "-", ""));
                Container container = new Container(id, this);
                container.setRootDir(new File(homeDir, ImageFs.USER + "-" + container.id));
                File configFile = container.getConfigFile();
                if (!configFile.isFile() || configFile.length() == 0) continue;
                JSONObject data = new JSONObject(FileUtils.readString(configFile));
                container.loadData(data);
                com.winlator.cmod.core.PrismRetiredComponents.sanitizeContainerDxConfig(context, container);
                String configuredFexCore = container.getFEXCoreVersion();
                if (DefaultVersion.isRetiredBundledFexCoreVersion(configuredFexCore)
                        && !ContentsManager.hasInstalledContentVersion(
                                context,
                                ContentProfile.ContentType.CONTENT_TYPE_FEXCORE,
                                configuredFexCore)) {
                    // Migrate retired bundled FEXCore versions -> DefaultVersion.FEXCORE while keeping
                    // extraData.fexcoreVersion intact so launch still extracts the new bundled archive.
                    container.setFEXCoreVersion(DefaultVersion.FEXCORE);
                    container.saveData();
                }
                containers.add(container);
                maxContainerId = Math.max(maxContainerId, container.id);
            } catch (Exception e) {
                Log.e("ContainerManager", "Error loading container from " + file.getName(), e);
            }
        }
    }


    public Context getContext() {
        return context;
    }


    public void activateContainer(Container container) {
        container.setRootDir(new File(homeDir, ImageFs.USER+"-"+container.id));

        WineThemeManager.getUserWallpaperFile(context);

        File file = new File(homeDir, ImageFs.USER);
        if (file.exists() && !FileUtils.isSymlink(file) && file.isDirectory()) {
            Log.w("ContainerManager", "Repairing stale real xuser directory before activation");
            if (!FileUtils.delete(file)) {
                Log.e("ContainerManager", "Unable to remove stale xuser directory: " + file.getAbsolutePath());
            }
        }
        else if (file.exists() && !file.delete()) {
            Log.e("ContainerManager", "Unable to remove stale xuser alias: " + file.getAbsolutePath());
        }

        FileUtils.symlink("./"+ImageFs.USER+"-"+container.id, file.getPath());
        if (!FileUtils.isSymlink(file)) {
            Log.e("ContainerManager", "Unable to activate container: xuser alias was not created for container " + container.id);
        }
    }

    public void createContainerAsync(final JSONObject data, ContentsManager contentsManager, Callback<Container> callback) {
        final Handler handler = new Handler();
        Executors.newSingleThreadExecutor().execute(() -> {
            final Container container = createContainer(data, contentsManager);
            handler.post(() -> callback.call(container));
        });
    }

    public void duplicateContainerAsync(Container container, Runnable callback) {
        final Handler handler = new Handler();
        Executors.newSingleThreadExecutor().execute(() -> {
            duplicateContainer(container);
            handler.post(callback);
        });
    }

    public void removeContainerAsync(Container container, Runnable callback) {
        final Handler handler = new Handler();
        Executors.newSingleThreadExecutor().execute(() -> {
            removeContainer(container);
            handler.post(callback);
        });
    }

    private int findNextContainerId() {
        int id = Math.max(1, maxContainerId + 1);
        while (new File(homeDir, ImageFs.USER + "-" + id).exists()) id++;
        return id;
    }

    private Container createContainer(JSONObject data, ContentsManager contentsManager) {
        try {
            int id = findNextContainerId();
            data.put("id", id);

            File containerDir = new File(homeDir, ImageFs.USER+"-"+id);
            if (!containerDir.mkdirs()) {
                Log.e("ContainerManager", "Unable to create container directory: " + containerDir);
                return null;
            }

            Container container = new Container(id, this);
            container.setRootDir(containerDir);
            container.loadData(data);
            com.winlator.cmod.core.PrismRetiredComponents.sanitizeContainerDxConfig(context, container);

            container.setWineVersion(data.getString("wineVersion"));

            if (!extractContainerPatternFile(container, container.getWineVersion(), contentsManager, containerDir, null)) {
                FileUtils.delete(containerDir);
                return null;
            }

//            // Extract the selected graphics driver files
//            String driverVersion = container.getGraphicsDriverVersion();
//            if (!extractGraphicsDriverFiles(driverVersion, containerDir, null)) {
//                FileUtils.delete(containerDir);
//                return null;
//            }

            container.saveData();
            maxContainerId = Math.max(maxContainerId, id);
            containers.add(container);
            return container;
        } catch (JSONException e) {
            e.printStackTrace();
        }
        return null;
    }


    private void duplicateContainer(Container srcContainer) {
        int id = findNextContainerId();

        File dstDir = new File(homeDir, ImageFs.USER + "-" + id);
        if (!dstDir.mkdirs()) return;

        // Use the refactored copy method that doesn't require a Context for File operations
        if (!FileUtils.copy(srcContainer.getRootDir(), dstDir, file -> FileUtils.chmod(file, 0771))) {
            FileUtils.delete(dstDir);
            return;
        }

        Container dstContainer = new Container(id, this);
        dstContainer.setRootDir(dstDir);
        String copyName = srcContainer.getName() + " (" + context.getString(R.string._copy) + ")";
        boolean loadedFromJson = false;
        File srcConfigFile = srcContainer.getConfigFile();
        if (srcConfigFile.isFile() && srcConfigFile.length() > 0) {
            try {
                JSONObject data = new JSONObject(FileUtils.readString(srcConfigFile));
                data.put("id", id);
                data.put("name", copyName);
                JSONObject extra = data.optJSONObject("extraData");
                if (extra != null) {
                    extra.remove("imgVersion");
                }
                dstContainer.loadData(data);
                com.winlator.cmod.core.PrismRetiredComponents.sanitizeContainerDxConfig(context, dstContainer);
                loadedFromJson = true;
            } catch (JSONException e) {
                Log.w("ContainerManager", "Failed to clone container JSON, falling back to field copy", e);
            }
        }
        if (!loadedFromJson) {
            dstContainer.setName(copyName);
            dstContainer.setScreenSize(srcContainer.getScreenSize());
            dstContainer.setEnvVars(srcContainer.getEnvVars());
            dstContainer.setCPUList(srcContainer.getCPUList());
            dstContainer.setCPUListWoW64(srcContainer.getCPUListWoW64());
            dstContainer.setSyncCpuTopology(srcContainer.isSyncCpuTopology());
            dstContainer.setGraphicsDriver(srcContainer.getGraphicsDriver());
            dstContainer.setGraphicsDriverConfig(srcContainer.getGraphicsDriverConfig());
            dstContainer.setRendererNative(srcContainer.getRendererNative());
            dstContainer.setRendererPresentMode(srcContainer.getRendererPresentMode());
            dstContainer.setRendererDriverId(srcContainer.getRendererDriverId());
            dstContainer.setRendererFilterMode(srcContainer.getRendererFilterMode());
            dstContainer.setRendererSwapRB(srcContainer.getRendererSwapRB());
            dstContainer.setEmulator(srcContainer.getEmulator());
            dstContainer.setDXWrapper(srcContainer.getDXWrapper());
            dstContainer.setDXWrapperConfig(srcContainer.getDXWrapperConfig());
            dstContainer.setAudioDriver(srcContainer.getAudioDriver());
            dstContainer.setWinComponents(srcContainer.getWinComponents());
            dstContainer.setDrives(srcContainer.getDrives());
            dstContainer.setShowFPS(srcContainer.isShowFPS());
            dstContainer.setFullscreenStretched(srcContainer.isFullscreenStretched());
            dstContainer.setInputType(srcContainer.getInputType());
            dstContainer.setStartupSelection(srcContainer.getStartupSelection());
            dstContainer.setBox64Version(srcContainer.getBox64Version());
            dstContainer.setBox64Preset(srcContainer.getBox64Preset());
            dstContainer.setFEXCoreVersion(srcContainer.getFEXCoreVersion());
            dstContainer.setFEXCorePreset(srcContainer.getFEXCorePreset());
            dstContainer.setDesktopTheme(srcContainer.getDesktopTheme());
            dstContainer.setMidiSoundFont(srcContainer.getMIDISoundFont());
            dstContainer.setLC_ALL(srcContainer.getLC_ALL());
            dstContainer.setExclusiveXInput(srcContainer.isExclusiveXInput());
            dstContainer.setForceSsbs(srcContainer.isForceSsbs());
            dstContainer.setWineVersion(srcContainer.getWineVersion());
        }
        dstContainer.saveData();

        maxContainerId = Math.max(maxContainerId, id);
        containers.add(dstContainer);
    }


    public void removeContainer(Container container) {
        if (FileUtils.delete(container.getRootDir())) containers.remove(container);
    }

    public ArrayList<Shortcut> loadShortcuts() {
        ArrayList<Shortcut> shortcuts = new ArrayList<>();
        for (Container container : containers) {
            File desktopDir = container.getDesktopDir();
            ArrayList<File> files = new ArrayList<>();
            if (desktopDir.exists()) {
                File[] listed = desktopDir.listFiles();
                if (listed != null) files.addAll(Arrays.asList(listed));
            }
            if (files != null) {
                for (File file : files) {
                    String fileName = file.getName();
                    if (fileName.endsWith(".lnk")) {
                        String filePath = file.getPath();
                        File desktopFile = new File(filePath.substring(0, filePath.lastIndexOf(".")) + ".desktop");
                        if (!desktopFile.exists()) {
                            MSLink.createDesktopFile(file, context);
                            Shortcut sc = new Shortcut(container, desktopFile);
                            Shortcut.migrateRetiredBundledFexCore(sc, context);
                            com.winlator.cmod.core.PrismRetiredComponents.sanitizeShortcutDxConfig(context, sc);
                            shortcuts.add(sc);
                        }
                    }
                    else if (fileName.endsWith(".desktop")) {
                        Shortcut sc = new Shortcut(container, file);
                        Shortcut.migrateRetiredBundledFexCore(sc, context);
                        com.winlator.cmod.core.PrismRetiredComponents.sanitizeShortcutDxConfig(context, sc);
                        shortcuts.add(sc);
                    }
                }
            }
        }

        shortcuts.sort(Comparator.comparing(a -> a.name));
        return shortcuts;
    }

    public int getNextContainerId() {
        return findNextContainerId();
    }

    public Container getContainerById(int id) {
        for (Container container : containers) if (container.id == id) return container;
        return null;
    }

    private void extractCommonDlls(WineInfo wineInfo, String srcName, String dstName, File containerDir, OnExtractFileListener onExtractFileListener) throws JSONException {
        File srcDir = new File(wineInfo.path + "/lib/wine/" + srcName);

        File staleIcuDll = new File(containerDir, ".wine/drive_c/windows/" + dstName + "/icu.dll");
        if (staleIcuDll.exists() && !FileUtils.delete(staleIcuDll))
            throw new JSONException("Could not remove incompatible " + dstName + "/icu.dll");

        File[] srcfiles = srcDir.listFiles(file -> file.isFile());
        if (srcfiles == null) throw new JSONException("Missing Wine files");

        for (File file : srcfiles) {
            String dllName = file.getName();
            if (dllName.equals("iexplore.exe") && wineInfo.isArm64EC() && srcName.equals("aarch64-windows"))
                file = new File(wineInfo.path + "/lib/wine/" + "i386-windows/iexplore.exe");
            if (dllName.equals("tabtip.exe") || dllName.equals("icu.dll"))
                continue;
            File dstFile = new File(containerDir, ".wine/drive_c/windows/" + dstName + "/" + dllName);
            if (dstFile.exists()) continue;
            if (onExtractFileListener != null ) {
                dstFile = onExtractFileListener.onExtractFile(dstFile, 0);
                if (dstFile == null) continue;
            }
            FileUtils.copy(file, dstFile);
        }
    }

    public boolean extractContainerPatternFile(Container container, String wineVersion, ContentsManager contentsManager, File containerDir, OnExtractFileListener onExtractFileListener) {
        WineInfo wineInfo = WineInfo.fromIdentifier(context, contentsManager, wineVersion);
        if (wineInfo.path == null || wineInfo.path.isEmpty()) return false;
        String containerPattern = wineVersion + "_container_pattern.tzst";
        boolean result = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, containerPattern, containerDir, onExtractFileListener);

        if (!result) {
            File containerPatternFile = new File(wineInfo.path + "/prefixPack.txz");
            // Wine prefixes contain absolute drive symlinks (d:, e:, z:) under .wine/dosdevices.
            result = TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, containerPatternFile, containerDir, null, true);
        }

        if (result) {
            try {
                if (wineInfo.isArm64EC())
                    extractCommonDlls(wineInfo, "aarch64-windows", "system32", containerDir, onExtractFileListener); // arm64ec only
                else
                    extractCommonDlls(wineInfo, "x86_64-windows", "system32", containerDir, onExtractFileListener);

                extractCommonDlls(wineInfo, "i386-windows", "syswow64", containerDir, onExtractFileListener);
            }
            catch (JSONException e) {
                return false;
            }
        }
   
        return result;
    }

    public Container getContainerForShortcut(Shortcut shortcut) {
        // Search for the container by its ID
        for (Container container : containers) {
            if (container.id == shortcut.getContainerId()) {
                return container;
            }
        }
        return null;  // Return null if no matching container is found
    }

    // Utility method to run on UI thread
    private void runOnUiThread(Runnable action) {
        new Handler(Looper.getMainLooper()).post(action);
    }



}

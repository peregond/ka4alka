using System.Collections.ObjectModel;
using System.IO;
using System.Text.Json;
using MonoTorrent;
using MonoTorrent.Client;
namespace Kachalka;
public sealed partial class DownloadService
{
    ClientEngine? engine;
    readonly Dictionary<string,TorrentManager> managers=[];
    readonly Dictionary<string,(PayloadMeter Down,PayloadMeter Up)> meters=[];
    // Peers that sent file data in the last moments, counted off the engine's loop; the row shows the latest count.
    readonly Dictionary<string,int> sendingPeers=[];readonly HashSet<string> countingPeers=[];
    readonly Dictionary<TorrentManager,Task> stoppingTasks=[];
    readonly HashSet<string> pendingResume=[];
    readonly Dictionary<string,(string State,DateTime Utc)> diagnosticStates=[];
    readonly SemaphoreSlim gate=new(1,1);
    readonly string queuePath=Path.Combine(Preferences.DataDir,"queue.json");
    public ObservableCollection<DownloadItem> Items {get;}=[];
    public bool EngineCreated => engine!=null;
    readonly EngineSettings? customSettings;
    readonly IReadOnlyList<string> publicTrackers;
    public int DownloadLimitKbps {get;private set;}
    public int UploadLimitKbps {get;private set;}
    public DownloadService(EngineSettings? settings=null,int? downloadLimitKbps=null,int? uploadLimitKbps=null,IReadOnlyList<string>? publicTrackers=null,DownloadSpace? downloadSpace=null)
    {
        space=downloadSpace??new();
        customSettings=settings;
        this.publicTrackers=publicTrackers??MagnetDiscovery.PublicTrackers;
        DownloadLimitKbps=Math.Clamp(downloadLimitKbps??settings?.MaximumDownloadRate/1024??0,0,int.MaxValue/1024);
        UploadLimitKbps=Math.Clamp(uploadLimitKbps??settings?.MaximumUploadRate/1024??0,0,int.MaxValue/1024);
        if(!File.Exists(queuePath))return;
        var restored=JsonSerializer.Deserialize<List<DownloadItem>>(File.ReadAllText(queuePath))??[];
        if(DownloadOrdering.AssignMissingAddedUtc(restored,File.GetLastWriteTimeUtc(queuePath)))SaveQueue(restored);
        foreach(var item in restored)
        {
            item.HasCompletedDownload|=item.Progress>=100;
            if(!item.Paused&&!item.LowSpacePaused&&!item.FilesMissing)pendingResume.Add(item.Id);
            if(item.Completed)completionNotified.Add(item.Id);
            item.Paused=true;item.Busy=false;item.Status="На паузе";item.Stats=$"{item.Progress:F1}% · на паузе";item.Hint="";
            item.DownloadRate=0;item.UploadRate=0;item.TotalBytes=KnownTotal(item.Files);Items.Add(item);
            ApplyReliabilityStatus(item);
        }
        _=CheckCompletedFilesAsync(true);
    }
    // Pieces are kept in memory until they can be written in larger blocks, so a fast
    // release waits on the disk less often. 64 MB on computers with at least 6 GB of
    // memory, 32 MB otherwise.
    public static int DiskCacheFor(long memoryBytes)=>memoryBytes>=6L*1024*1024*1024?64*1024*1024:32*1024*1024;
    static int DiskCache=>DiskCacheFor(GC.GetGCMemoryInfo().TotalAvailableMemoryBytes);
    ClientEngine Engine
    {
        get
        {
            if(engine!=null)return engine;
            // Port forwarding (UPnP/NAT-PMP) lets peers behind NAT connect to us; a
            // fresh release with few seeders otherwise finds most peers unreachable.
            var builder=customSettings!=null?new EngineSettingsBuilder(customSettings):new EngineSettingsBuilder {
                CacheDirectory=Path.Combine(Preferences.DataDir,"cache"), MaximumConnections=150, MaximumHalfOpenConnections=16, DiskCacheBytes=DiskCache,
                AutoSaveLoadFastResume=true,AutoSaveLoadMagnetLinkMetadata=true,AllowPortForwarding=true
            };
            builder.MaximumDownloadRate=DownloadLimitKbps*1024;builder.MaximumUploadRate=UploadLimitKbps*1024;
            if(customSettings==null)
            {
                try{if(DhtBootstrap.EnsureSeed(builder.CacheDirectory))DiagnosticLog.Write("dht-bootstrap-seeded",new{Routers=DhtBootstrap.Routers.Count});}
                catch(Exception error)when(error is IOException or UnauthorizedAccessException){DiagnosticLog.Write("dht-bootstrap-error",new{Error=error.Message});}
            }
            engine=new ClientEngine(builder.ToSettings());
            return engine;
        }
    }
    public async Task SetLimitsAsync(int downloadKbps,int uploadKbps)
    {
        if(downloadKbps<0||uploadKbps<0||downloadKbps>int.MaxValue/1024||uploadKbps>int.MaxValue/1024)throw new ArgumentOutOfRangeException(nameof(downloadKbps),"Укажи скорость от 0 до 2097151 КБ/с.");
        await gate.WaitAsync();
        try
        {
            if(engine!=null){var builder=new EngineSettingsBuilder(engine.Settings){MaximumDownloadRate=downloadKbps*1024,MaximumUploadRate=uploadKbps*1024};await engine.UpdateSettingsAsync(builder.ToSettings());}
            DownloadLimitKbps=downloadKbps;UploadLimitKbps=uploadKbps;
        }
        finally{gate.Release();}
    }
    public async Task<int> SetGroupAsync(bool completed,bool paused)
    {
        Update();int changed=0;
        foreach(var item in Items.ToArray().Where(x=>x.Completed==completed))if(!item.Busy&&item.Paused!=paused){await SetPausedAsync(item,paused);if(item.Paused==paused)changed++;}
        return changed;
    }
    public void Save()=>SaveQueue(Items);
    void SaveQueue(IEnumerable<DownloadItem> items)
    {
        Directory.CreateDirectory(Preferences.DataDir);
        File.WriteAllText(queuePath+".tmp",JsonSerializer.Serialize(items));File.Move(queuePath+".tmp",queuePath,true);
    }
    public int PendingResumeCount=>pendingResume.Count;
    public async Task<int> ResumePendingAsync()
    {
        var restored=0;
        foreach(var id in pendingResume.ToArray())
        {
            pendingResume.Remove(id);
            var item=Items.FirstOrDefault(x=>x.Id==id);
            if(item==null||!item.Paused)continue;
            try{await Toggle(item);if(!item.Paused)restored++;}
            catch(Exception error){item.Status="Не удалось продолжить: "+error.Message;item.Refresh();Save();}
        }
        return restored;
    }
    static string HashKey(InfoHashes hashes)=>hashes.V1?.ToHex()??hashes.V2?.ToHex()??"";
    static string? ExistingHash(DownloadItem item)
    {
        if(!string.IsNullOrWhiteSpace(item.InfoHash))return item.InfoHash;
        try{return item.Source.StartsWith("magnet:",StringComparison.OrdinalIgnoreCase)?HashKey(MagnetLink.Parse(item.Source).InfoHashes):File.Exists(item.Source)?HashKey(Torrent.Load(item.Source).InfoHashes):null;}
        catch{return null;}
    }
    // Managers are created streaming-enabled: only those have a StreamProvider, which lets a device on the home network watch a file before it is finished.
    async Task<TorrentManager> Manager(DownloadItem item)
    {
        if(managers.TryGetValue(item.Id,out var current))return current;
        var settings=new TorrentSettingsBuilder{MaximumConnections=60}.ToSettings();
        var manager=item.Source.StartsWith("magnet:",StringComparison.OrdinalIgnoreCase)
          ? await Engine.AddStreamingAsync(MagnetLink.Parse(item.Source),item.Folder,settings)
          : await Engine.AddStreamingAsync(item.Source,item.Folder,settings);
        try
        {
            if(MagnetDiscovery.Fallbacks(item.ReleaseSource,publicTrackers) is {} fallbacks)
                await MagnetDiscovery.ConfigureAsync(manager,fallbacks);
        }
        catch{await Engine.RemoveAsync(manager);throw;}
        manager.ConnectionAttemptFailed+=(_,failure)=>DiagnosticLog.Write("peer-connection-failed",new{item.Id,item.ReleaseSource,item.InfoHash,Reason=failure.Reason.ToString()});
        managers[item.Id]=manager;meters[item.Id]=(new(),new());
        if(!manager.HasMetadata)WatchMetadata(item,manager);
        return manager;
    }
    public async Task<DownloadItem> Add(string source,string folder,MediaItem? media=null,string? imageUrl=null,SourceEntry? release=null,
        string? remoteSenderId=null,string? remoteRequestId=null,string? remoteSenderFingerprint=null,string? remoteContentDigest=null)
    {
        var requestedAfterClose=closeRequested;
        await gate.WaitAsync();
        try {
            if(closeRequested)
            {
                // Explicit reuse after Close is supported by the core, but an
                // older queued click must never reopen an engine during exit.
                if(!requestedAfterClose)throw new OperationCanceledException(lifetime.Token);
                lifetime.Dispose();lifetime=new();closeRequested=false;
            }
            source=source.Trim();
            if(remoteSenderId!=null&&remoteRequestId!=null)
            {
                var received=Items.FirstOrDefault(x=>x.RemoteSenderId==remoteSenderId&&x.RemoteRequestId==remoteRequestId&&x.RemoteSenderFingerprint==remoteSenderFingerprint);
                if(received!=null)
                {
                    if(remoteContentDigest!=null&&received.RemoteContentDigest!=remoteContentDigest)throw new InvalidOperationException("Этот запрос уже использован для другой раздачи.");
                    return received;
                }
            }
            string name="Получение метаданных…";
            string identity;
            if(source.StartsWith("magnet:",StringComparison.OrdinalIgnoreCase)){MagnetLink magnet;try{magnet=MagnetLink.Parse(source);}catch(Exception e)when(e is ArgumentException or FormatException){throw new FormatException("Некорректная magnet-ссылка. Проверь полный адрес раздачи.",e);}name=string.IsNullOrWhiteSpace(magnet.Name)?name:magnet.Name;identity=HashKey(magnet.InfoHashes);}
            else {
                if(!File.Exists(source)||new FileInfo(source).Length>10*1024*1024)throw new InvalidOperationException("Выбери .torrent-файл размером до 10 МБ.");
                var torrent=await Torrent.LoadAsync(source);name=torrent.Name;identity=HashKey(torrent.InfoHashes);
                var folderCache=Path.Combine(Preferences.DataDir,"torrents");Directory.CreateDirectory(folderCache);
                var cached=Path.Combine(folderCache,Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(await File.ReadAllBytesAsync(source)))+".torrent");
                if(!File.Exists(cached))File.Copy(source,cached);source=cached;
            }
            var duplicate=Items.FirstOrDefault(x=>x.Source==source||identity.Length>0&&string.Equals(ExistingHash(x),identity,StringComparison.OrdinalIgnoreCase));
            if(duplicate!=null)
            {
                if(remoteSenderId!=null&&remoteRequestId!=null)return duplicate;
                throw new InvalidOperationException("Эта раздача уже в очереди.");
            }
            await Task.Run(()=>Directory.CreateDirectory(folder),CancellationToken.None).WaitAsync(lifetime.Token);
            var item=new DownloadItem
            {
                Source=source,Folder=folder,Name=name,InfoHash=identity,AddedUtc=DateTime.UtcNow,
                RemoteSenderId=remoteSenderId,RemoteRequestId=remoteRequestId,RemoteSenderFingerprint=remoteSenderFingerprint,
                RemoteContentDigest=remoteContentDigest,
                ImageUrl=!string.IsNullOrWhiteSpace(media?.ImageUrl)?media.ImageUrl:!string.IsNullOrWhiteSpace(imageUrl)?imageUrl:null,
                MediaTitle=media?.Title,MediaSection=media?.Section,MediaPageUrl=media?.PageUrl,MediaYear=media?.Year??0,
                ReleaseTitle=release?.Title,ReleaseSource=release?.Source,ReleaseId=release?.Id,ReleasePageUrl=release?.PageUrl,ReleaseUrl=release?.TorrentUrl
            };
            TorrentManager? manager=null;
            try
            {
                manager=await Manager(item);
                SnapshotFiles(item,manager);Items.Add(item);
                if(await EnsureSpaceAsync(item,manager,lifetime.Token))
                {
                    await manager.StartAsync();item.Paused=false;item.LastStartedUtc=DateTime.UtcNow;meters[item.Id].Down.Sample(item.LastStartedUtc,item.LastStartedUtc,manager.Monitor.DataBytesReceived);meters[item.Id].Up.Sample(item.LastStartedUtc,item.LastStartedUtc,manager.Monitor.DataBytesSent);item.Status="Поиск участников…";ApplyReliabilityStatus(item);item.Refresh();
                }
                Save();await ReleaseIdleEngine();return item;
            }
            catch
            {
                Items.Remove(item);
                if(manager!=null){try{await manager.StopAsync(TimeSpan.FromSeconds(2));await Engine.RemoveAsync(manager);}catch{}managers.Remove(item.Id);meters.Remove(item.Id);CancelMetadataWatch(item.Id);}
                await ReleaseIdleEngine();
                throw;
            }
        }finally{gate.Release();}
    }
    public enum TorrentUpdate {Unchanged,Updated}
    // A tracker keeps one topic and swaps its torrent as a running series gains episodes. The queued task takes the new
    // torrent in place: the files already on disk are found again by the hash check and only the new part is fetched.
    public async Task<TorrentUpdate> ReplaceTorrentAsync(DownloadItem item,string source)
    {
        if(item.Busy)throw new InvalidOperationException("С этой загрузкой сейчас что-то происходит. Попробуй чуть позже.");
        item.Busy=true;item.Refresh();await gate.WaitAsync();
        try
        {
            if(!Items.Contains(item))throw new InvalidOperationException("Эта загрузка уже убрана из очереди.");
            string identity,name;
            if(source.StartsWith("magnet:",StringComparison.OrdinalIgnoreCase)){var magnet=MagnetLink.Parse(source);identity=HashKey(magnet.InfoHashes);name=string.IsNullOrWhiteSpace(magnet.Name)?item.Name:magnet.Name;}
            else
            {
                if(!File.Exists(source)||new FileInfo(source).Length>10*1024*1024)throw new InvalidOperationException("Выбери .torrent-файл размером до 10 МБ.");
                var torrent=await Torrent.LoadAsync(source);identity=HashKey(torrent.InfoHashes);name=torrent.Name;
                var cache=Path.Combine(Preferences.DataDir,"torrents");Directory.CreateDirectory(cache);
                var cached=Path.Combine(cache,Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(await File.ReadAllBytesAsync(source)))+".torrent");
                if(!File.Exists(cached))File.Copy(source,cached);source=cached;
            }
            if(string.Equals(identity,ExistingHash(item),StringComparison.OrdinalIgnoreCase))return TorrentUpdate.Unchanged;
            if(Items.Any(x=>x!=item&&string.Equals(ExistingHash(x),identity,StringComparison.OrdinalIgnoreCase)))throw new InvalidOperationException("Обновлённая раздача уже стоит в очереди отдельной задачей.");
            var resume=!item.Paused;
            pendingResume.Remove(item.Id);CancelMetadataWatch(item.Id);
            if(managers.TryGetValue(item.Id,out var old)){await StopManager(old);await Engine.RemoveAsync(old);managers.Remove(item.Id);meters.Remove(item.Id);}
            item.Source=source;item.InfoHash=identity;item.Name=name;item.Files=[];item.Paused=true;
            item.HasCompletedDownload=false;item.FilesMissing=false;item.MissingFilesMessage="";item.Progress=0;item.Hint="";completionNotified.Remove(item.Id);
            Save();
            if(resume)
            {
                var fresh=await Manager(item);SnapshotFiles(item,fresh);
                if(await EnsureSpaceAsync(item,fresh,lifetime.Token)){await fresh.StartAsync();item.Paused=false;item.LowSpacePaused=false;item.SpacePauseMessage="";item.SpaceCheckFailed=false;item.LastStartedUtc=DateTime.UtcNow;}
            }
            Update();Save();await ReleaseIdleEngine();
            DiagnosticLog.Write("download-torrent-updated",new{item.Id,item.ReleaseSource,item.InfoHash});
            return TorrentUpdate.Updated;
        }
        finally{item.Busy=false;item.Refresh();gate.Release();}
    }
    public Task Toggle(DownloadItem item)=>SetPausedAsync(item,!item.Paused);
    public async Task SetPausedAsync(DownloadItem item,bool paused,bool redownload=false)
    {
        if(item.Busy)return;pendingResume.Remove(item.Id);item.Busy=true;item.Refresh();
        await gate.WaitAsync();
        try
        {
            if(!Items.Contains(item)||item.Paused==paused)return;
            if(!paused&&!redownload&&!await ProtectCompletedFilesAsync(item)){await ReleaseIdleEngine();return;}
            var manager=await Manager(item);
            if(!paused)
            {
                if(redownload)
                {
                    await StopManager(manager);await manager.SetNeedsHashCheckAsync();
                    item.HasCompletedDownload=false;item.FilesMissing=false;item.MissingFilesMessage="";item.Progress=0;item.Hint="";completionNotified.Remove(item.Id);Save();
                }
                SnapshotFiles(item,manager);
                if(!await EnsureSpaceAsync(item,manager,lifetime.Token)){Update();Save();await ReleaseIdleEngine();return;}
                lifetime.Token.ThrowIfCancellationRequested();await manager.StartAsync();item.Paused=false;item.LowSpacePaused=false;item.SpacePauseMessage="";item.SpaceCheckFailed=false;item.LastStartedUtc=DateTime.UtcNow;
            }
            else
            {
                // A pause may beat the next presentation tick after the final piece arrives.
                // Keep completed-file protection even when Seeding was never displayed.
                if(manager.HasMetadata&&manager.Progress>=100)item.HasCompletedDownload=true;
                await StopManager(manager);item.Paused=true;item.LowSpacePaused=false;item.SpacePauseMessage="";item.SpaceCheckFailed=false;
            }
            Update();Save();await ReleaseIdleEngine();
        }
        catch(Exception error){item.DownloadRate=0;item.UploadRate=0;item.Status="Ошибка: "+error.Message;item.Refresh();Save();throw;}
        finally{item.Busy=false;item.Refresh();gate.Release();}
    }
    public async Task Remove(DownloadItem item,bool deleteFiles=false)
    {
        if(item.Busy){DiagnosticLog.Write("download-remove-busy",new{item.Id,DeleteFiles=deleteFiles});return;}
        item.Busy=true;item.Refresh();await gate.WaitAsync();
        var phase="queue";
        try
        {
            // A stale button must not delete files after the task has already
            // been removed (or after another operation changes the queue).
            if(!Items.Contains(item))return;
            DiagnosticLog.Write("download-remove-started",new{item.Id,DeleteFiles=deleteFiles,Files=item.Files.Count,ManagerAvailable=managers.ContainsKey(item.Id)});
            pendingResume.Remove(item.Id);
            CancelMetadataWatch(item.Id);
            phase="stop";
            if(managers.TryGetValue(item.Id,out var manager)){await StopManager(manager);item.Paused=true;SnapshotFiles(item,manager);item.DownloadRate=0;item.UploadRate=0;item.Remaining="";item.PeersText="";item.Indeterminate=false;item.Status="На паузе";await Engine.RemoveAsync(manager);managers.Remove(item.Id);meters.Remove(item.Id);}
            if(deleteFiles)
            {
                phase="files";
                var paths=item.Files.SelectMany(f=>new[]{f.FullPath,f.IncompletePath}).Where(p=>!string.IsNullOrWhiteSpace(p)).Select(Path.GetFullPath).Distinct(StringComparer.OrdinalIgnoreCase).ToArray();
                var shared=Items.Where(x=>x!=item).SelectMany(x=>x.Files).SelectMany(f=>new[]{f.FullPath,f.IncompletePath}).Where(p=>!string.IsNullOrWhiteSpace(p)).Select(Path.GetFullPath).ToHashSet(StringComparer.OrdinalIgnoreCase);
                foreach(var path in paths)
                {
                    if(shared.Contains(path))throw new IOException("Файл используется другой задачей. Сначала убери её из очереди.");
                }
                await DownloadFiles.DeleteAsync(item.Folder,paths,lifetime.Token);
            }
            phase="save";
            Items.Remove(item);diagnosticStates.Remove(item.Id);spaceChecks.Remove(item.Id);lastSpaceChecks.Remove(item.Id);completionNotified.Remove(item.Id);errorNotified.Remove(item.Id);Save();await ReleaseIdleEngine();
            DiagnosticLog.Write("download-remove-completed",new{item.Id,DeleteFiles=deleteFiles,Files=item.Files.Count});
        }
        catch(Exception error)
        {
            var deleted=error switch {DownloadFileDeletionException deletion=>deletion.DeletedFiles,DownloadFileDeletionCanceledException canceled=>canceled.DeletedFiles,_=>0};
            DiagnosticLog.Write("download-remove-failed",new{item.Id,DeleteFiles=deleteFiles,Phase=phase,ErrorType=error.GetType().Name,HResult=error.InnerException?.HResult??error.HResult,DeletedFiles=deleted,Files=item.Files.Count});
            if(Items.Contains(item))
            {
                item.Status=deleteFiles?"Не удалось удалить файлы":"Не удалось удалить загрузку";
                item.Hint=(deleted>0?"Удалена часть файлов. ":"")+error.Message;
            }
            Save();await ReleaseIdleEngine();throw;
        }
        finally{item.Busy=false;item.Refresh();gate.Release();}
    }
    async void CountSendingPeers(string id,TorrentManager manager)
    {
        if(manager.State!=TorrentState.Downloading){sendingPeers.Remove(id);return;}
        if(!countingPeers.Add(id))return;
        try{var peers=await manager.GetPeersAsync();sendingPeers[id]=peers.Count(peer=>peer.Monitor.DownloadRate>0);}
        catch(Exception){sendingPeers.Remove(id);}
        finally{countingPeers.Remove(id);}
    }
    public void Update()
    {
        _=CheckCompletedFilesAsync();
        var now=DateTime.UtcNow;
        foreach(var item in Items){if(!managers.TryGetValue(item.Id,out var m))continue;
            item.Name=m.Torrent?.Name??item.Name;SnapshotFiles(item,m);
            var meter=meters[item.Id];var rate=meter.Down.Sample(now,item.LastStartedUtc,m.Monitor.DataBytesReceived);
            var upload=meter.Up.Sample(now,item.LastStartedUtc,m.Monitor.DataBytesSent);
            CountSendingPeers(item.Id,m);sendingPeers.TryGetValue(item.Id,out var sending);
            DownloadPresentation.Apply(item,new(m.State,item.Paused,m.Progress,m.Torrent?.Size,rate,upload,m.OpenConnections,m.Peers.Seeds,item.LastStartedUtc,meter.Down.LastPayloadUtc,m.Error?.Exception?.Message,TrackerHealth.From(m),sending),now);
            ApplyReliabilityStatus(item);
            ObserveNotices(item,m);
            var health=TrackerHealth.From(m);
            var fingerprint=$"{m.State}|{m.HasMetadata}|{m.OpenConnections}|{health.Responded}|{health.Failed}";
            if(!diagnosticStates.TryGetValue(item.Id,out var prior)||prior.State!=fingerprint||now-prior.Utc>TimeSpan.FromSeconds(60))
            {
                diagnosticStates[item.Id]=(fingerprint,now);
                DiagnosticLog.Write("torrent-network",new{item.Id,item.ReleaseSource,item.InfoHash,State=m.State.ToString(),Metadata=m.HasMetadata,Connections=m.OpenConnections,Seeds=m.Peers.Seeds,DhtEnabled=engine?.Settings.DhtEndPoint!=null,Trackers=m.TrackerManager.Tiers.SelectMany(t=>t.Trackers).Select(t=>new{Host=t.Uri.Host,Protocol=t.Uri.Scheme,Status=t.Status.ToString()}).ToArray()});
            }
            item.Refresh();
        }
    }
    /// <summary>True while the download is running, so a device on the home network can watch it before it finishes.</summary>
    public bool CanStream(DownloadItem item)=>!item.Paused&&managers.TryGetValue(item.Id,out var m)&&m.Torrent!=null&&m.Files.Count>0;
    /// <summary>A seekable stream of one file of a running download; reading it makes the engine fetch the needed pieces first.</summary>
    readonly Dictionary<string,Stream> liveStreams=[];
    public async Task<Stream> OpenStreamAsync(DownloadItem item,int index,CancellationToken cancel)
    {
        if(!managers.TryGetValue(item.Id,out var manager)||manager.Torrent==null||manager.StreamProvider==null||index<0||index>=manager.Files.Count)throw new InvalidOperationException("The download is not running.");
        // The engine allows one stream per torrent: a newer request (a seek) replaces the older one, whose pending read then ends.
        Stream? older;lock(liveStreams){liveStreams.Remove(item.Id,out older);}
        if(older!=null)await older.DisposeAsync();
        var opened=await manager.StreamProvider.CreateStreamAsync(manager.Files[index],true,cancel);
        lock(liveStreams)liveStreams[item.Id]=opened;
        return opened;
    }
    static void SnapshotFiles(DownloadItem item,TorrentManager manager)
    {
        if(manager.Files.Count>0)item.Files=manager.Files.Select(f=>new DownloadFile(f.Path,f.DownloadCompleteFullPath,f.DownloadIncompleteFullPath,f.Length,f.BitField.PercentComplete)).ToList();
    }
    static long? KnownTotal(IReadOnlyList<DownloadFile> files)
    {
        if(files.Count==0)return null;
        long total=0;
        foreach(var file in files)
        {
            if(file.Size<0||total>long.MaxValue-file.Size)return null;
            total+=file.Size;
        }
        return total;
    }
    Task StopManager(TorrentManager manager)
    {
        if(stoppingTasks.TryGetValue(manager,out var stopping)&&!stopping.IsCompleted)return stopping;
        if(manager.State==TorrentState.Stopped)return Task.CompletedTask;
        return stoppingTasks[manager]=StopAfterStartup();
        async Task StopAfterStartup()
        {
            // Metadata completion precedes MonoTorrent's automatic startup.
            // Its final mode change must finish before a stop can persist.
            try
            {
                while(!closeRequested&&manager.HasMetadata&&manager.State is (TorrentState.Metadata or TorrentState.Starting or TorrentState.Hashing or TorrentState.HashingPaused))
                    await Task.Delay(25,lifetime.Token);
            }
            catch(OperationCanceledException)when(closeRequested)
            {
                // Close cancels startup waits, then still requests the real
                // stop within its existing deadline before disposing engine.
            }
            if(manager.State!=TorrentState.Stopped)await manager.StopAsync(TimeSpan.FromSeconds(2));
        }
    }
    public async Task Close()
    {
        var clock=System.Diagnostics.Stopwatch.StartNew();closeRequested=true;lifetime.Cancel();CancelAllMetadataWatches();Update();Save();
        if(!await gate.WaitAsync(TimeSpan.FromSeconds(2)))return;
        try
        {
            if(engine==null)return;
            try
            {
                var remaining=TimeSpan.FromSeconds(2)-clock.Elapsed;
                if(remaining>TimeSpan.Zero)await Task.WhenAll(managers.Values.Select(StopManager)).WaitAsync(remaining);
                Update();Save();
            }
            catch(TimeoutException){DiagnosticLog.Write("torrent-close-deadline",new{Count=Items.Count});}
            finally{engine.Dispose();engine=null;managers.Clear();meters.Clear();stoppingTasks.Clear();}
        }
        finally{gate.Release();}
    }
    async Task ReleaseIdleEngine(){if(engine!=null&&Items.All(x=>x.Paused)){CancelAllMetadataWatches();await Task.WhenAll(managers.Values.Select(StopManager));engine.Dispose();engine=null;managers.Clear();meters.Clear();stoppingTasks.Clear();}}
    public static string FormatBytes(long bytes){string[] units=["Б","КБ","МБ","ГБ"];double value=bytes;int i=0;while(value>=1024&&i<3){i++;value/=1024;}return $"{value:F1} {units[i]}";}
}

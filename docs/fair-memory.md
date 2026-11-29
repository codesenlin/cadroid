# 公平运行内存机制适配

cadroid 已接入 ITGSA 金标联盟的「公平运行内存机制」客户端广播。

## 系统广播

| Action | 含义 | 应用动作 |
| --- | --- | --- |
| `itgsa.intent.action.TRIM` | 内存预警 | 尽快释放可回收资源，3 秒内回调 |
| `itgsa.intent.action.KILL` | 异常查杀 | 保存现场，3 秒内回调后由系统结束进程 |

广播结构：

```text
common:  notifyType / notifyId / reason / action / callback
extra:   pss / pssLimit / heapSize / heapCapacity
```

`notifyType`：

```text
1000  物理内存异常
2000  Java 堆内存异常
```

## 回调

应用通过 `common.callback` 的 `IBinder` 回传：

```text
notifyType
notifyId
result      0 = 已处理，1 = 未处理
extra       reply: 处理说明
```

3 秒内未回传时，系统会按超时处理。

## 当前实现

代码：

```text
app/src/main/java/com/xero/ca/FairMemoryAdapter.kt
```

- `XApplication.onCreate()` 中注册动态广播接收器
- Android 13+ 使用 `RECEIVER_EXPORTED`
- 接收器在独立 `HandlerThread` 上处理，避免阻塞主线程
- `TRIM`：触发一次显式 GC，并通知 CA 清空拓展包缓存
- `KILL`：通知 CA `trySave()` 保存现场，再回传结果
- CA 回调通过 `FairMemoryAdapter.Listener` 注册，最多等待脚本线程 1.5 秒
- 回调通过 Binder `TRANSACTION_EXCEPTION_REPLY` 完成

## CA 回调

```text
TRIM → CA.Library.clearCache()
KILL → CA.trySave()
```

如果脚本还没准备好，或脚本线程在 1.5 秒内没有处理完，仍会向系统回传
`trimmed` / `timeout` / `no script`，不会让系统等待超时。

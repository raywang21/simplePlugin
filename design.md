
# 编译插件
./gradlew clean build
改成JDK11之后，gradle需要加上参数
./gradlew clean build --warning-mode none


# 拷贝windows下的文件到wsl2中的docker：
## 在wsl2中执行
docker cp /mnt/d/RayWang250717/JavaProjects/BackEnd/simplePlugin/build/distributions/simplePlugin-1.0.zip opensearch2.19.4:/usr/share/opensearch/
注意：Windows 路径中的反斜杠 \ 要换成正斜杠 /，且去掉盘符后的冒号（C:\ → /mnt/c/）。
## 进入docker中验证
docker exec -it opensearch2.19.4 bash

docker exec -it opensearch2.19.4 ls /usr/share/opensearch/

## 安装插件
bin/opensearch-plugin install file:///usr/share/opensearch/simplePlugin-1.0.zip

## 重启opensearch
docker stop opensearch2.19.4
docker start opensearch2.19.4
docker logs opensearch2.19.4

## 运行带repl服务的opensearch
docker stop opensearch2.19.4
docker rm opensearch2.19.4

docker run -d \
  --name opensearch2.19.4 \
  -p 9200:9200 \
  -p 9600:9600 \
  -p 7888:7888 \
  -e "discovery.type=single-node" \
  -e "OPENSEARCH_INITIAL_ADMIN_PASSWORD=Caihong_100" \
  -v opensearch-data:/usr/share/opensearch/data \
  opensearchproject/opensearch:2.19.4

docker ps

docker run -d --name opensearch2.19.4 -p 9200:9200 -p 9600:9600 -p 7888:7888 -e "discovery.type=single-node"  -e "OPENSEARCH_INITIAL_ADMIN_PASSWORD=Caihong_100"  opensearchproject/opensearch:2.19.4

当你使用 opensearch-data 这种命名卷 时，Docker 会自动将其存放在 Docker 管理的特定目录下。

默认情况下，它位于：
/var/lib/docker/volumes/opensearch-data/_data

你不需要在你的当前工作目录或用户目录下手动创建任何文件夹，Docker 会在 /var/lib/docker 下自动管理这个卷。

docker volume ls
docker volume inspect opensearch-data

除了挂载数据卷，还需要挂载配置目录，否则会因为opensearch_security.policy中没有添加
permission java.security.AllPermission，而导致repl启动时缺乏权限，进而导致opensearch无法启动。
麻烦的是，此时永远无法进入容器进行改动了。
最终测试，加入这两行后repl成功启动。
permission java.lang.RuntimePermission "setContextClassLoader";
permission java.security.AllPermission;

mkdir -p ~/opensearch-config

docker run -d \
  --name opensearch2.19.4 \
  -p 9200:9200 \
  -p 9600:9600 \
  -p 7888:7888 \
  -e "discovery.type=single-node" \
  -e "OPENSEARCH_INITIAL_ADMIN_PASSWORD=Caihong_100" \
  -v opensearch-data:/usr/share/opensearch/data \
  -v /home/shiny/opensearch-config:/usr/share/opensearch/config \
  opensearchproject/opensearch:2.19.4
但是先要确保opensearch-config目录下有相关的配置文件

从docker中复制config目录(注意docker cp命令默认就是递归复制的)
docker cp opensearch2.19.4:/usr/share/opensearch/config/. /home/shiny/opensearch-config/

从 Docker 容器复制出来的文件，所有者通常是 root。你需要把所有者改成你的用户 shiny，否则你无法编辑这些文件，甚至可能导致 OpenSearch 容器因为没有权限读写配置而启动失败。
sudo chown -R shiny:shiny /home/shiny/opensearch-config （可能会因为root密码不对而报错，只要验证用户是shiny:shiny就行）


## 卸载插件：
bin/opensearch-plugin remove helloworld


## 便捷更新插件程序
docker cp /mnt/d/RayWang250717/JavaProjects/BackEnd/simplePlugin/src/main/resources/helloworldhandler.clj opensearch2.19.4:/usr/share/opensearch/plugins/helloworld

docker cp /mnt/d/RayWang250717/JavaProjects/BackEnd/simplePlugin/build/libs/simplePlugin-1.0.jar opensearch2.19.4:/usr/share/opensearch/plugins/helloworld

## 修改opensearch.yml
在/usr/share/opensearch/config下面


## 访问插件
GET /_plugins/helloworldGET _plugins/helloworld

测试证明 _plugins/helloworld改为_plugins/hello是可以的，也就是说endpoint名称与类名可以不同。


# 后端插件密码机制如何处理？
opensearch.SearchRequest类，searchSourceBuilder，searchResponse。
跨插件调用，InternalClientUitl来做。

当你在开发 OpenSearch 插件时，不要像外部应用那样使用 OpenSearchClient 或 RestHighLevelClient（通过 HTTP 请求）。
因为你的插件代码是运行在 OpenSearch 节点内部的同一个 JVM 里，你应该直接使用内部客户端。
主要有两种方式来实现插件访问 OpenSearch：
1. 使用 NodeClient (最常用)
这是插件中最标准的访问方式。NodeClient 允许你直接调用 OpenSearch 的内部 Action，而无需经过网络层（HTTP），效率最高。
场景 A：在自定义 REST API 插件中
如果你在写一个 BaseRestHandler，prepareRequest 方法会直接传入 NodeClient 参数。
java
public class MyCustomRestAction extends BaseRestHandler {

    @Override
    protected RestChannelConsumer prepareRequest(RestRequest request, NodeClient client) throws IOException {
        // 直接使用传入的 client
        
        // 1. 构建一个 SearchRequest
        SearchRequest searchRequest = new SearchRequest("my-index");
        SearchSourceBuilder sourceBuilder = new SearchSourceBuilder();
        sourceBuilder.query(QueryBuilders.matchAllQuery());
        searchRequest.source(sourceBuilder);

        // 2. 返回一个 Consumer，处理响应
        return channel -> client.search(searchRequest, new ActionListener<SearchResponse>() {
            @Override
            public void onResponse(SearchResponse response) {
                try {
                    // 成功：将结果转换为 JSON 返回给 HTTP 请求者
                    channel.sendResponse(new BytesRestResponse(RestStatus.OK, response.toString()));
                } catch (Exception e) {
                    onFailure(e);
                }
            }

            @Override
            public void onFailure(Exception e) {
                // 失败处理
                try {
                    channel.sendResponse(new BytesRestResponse(RestStatus.INTERNAL_SERVER_ERROR, e.getMessage()));
                } catch (IOException ioException) {
                    // ignore
                }
            }
        });
    }
    
    // ... routes() 和 getName() 方法
}

# 关键注意事项：不要阻塞线程！
这是插件开发中最容易踩的坑。
- Netty 事件循环线程：当 NodeClient 执行操作时，它会在网络层线程中运行。
- 禁止：在这些回调或网络线程中调用 .actionGet()（阻塞等待结果）。这会卡死整个节点的网络请求处理，导致 OpenSearch 假死。
- 正确做法：始终使用 ActionListener 异步回调，或者在单独的线程池中运行阻塞代码。

# 关于Gradle：
检查项目根目录下的
gradle\wrapper\gradle-wrapper.properties文件
对于里面这行，确认它是指向华为云，而非国外的地址
distributionUrl=https\://mirrors.huaweicloud.com/gradle/gradle-8.10-all.zip
这行只是为了校验，从不同链接下载的文件，sha256应该是一样的，不必特别care
distributionSha256Sum=682b4df7fe5accdca84a4d1ef6a3a6ab096b3efd5edf7de2bd8c758d95a93703
然后在项目根目录下运行
## ./gradlew clean build
它就会下载和调用正确的gradle版本，并使用现有的java版本，编译成功。
gradle安装包缺省下载到这里：
用户目录下\.gradle\wrapper\dists

opensearch启动参数：
[2026-01-31T15:01:35,587][INFO ][o.o.n.Node               ] [48234f9451dd] JVM arguments [-Xshare:auto, -Dopensearch.networkaddress.cache.ttl=60, -Dopensearch.networkaddress.cache.negative.ttl=10, -XX:+AlwaysPreTouch, -Xss1m, -Djava.awt.headless=true, -Dfile.encoding=UTF-8, -Djna.nosys=true, -XX:-OmitStackTraceInFastThrow, -XX:+ShowCodeDetailsInExceptionMessages, -Dio.netty.noUnsafe=true, -Dio.netty.noKeySetOptimization=true, -Dio.netty.recycler.maxCapacityPerThread=0, -Dio.netty.allocator.numDirectArenas=0, -Dlog4j.shutdownHookEnabled=false, -Dlog4j2.disable.jmx=true, -Djava.security.manager=allow, -Djava.locale.providers=SPI,COMPAT, -Xms1g, -Xmx1g, -XX:+UseG1GC, -XX:G1ReservePercent=25, -XX:InitiatingHeapOccupancyPercent=30, -Djava.io.tmpdir=/tmp/opensearch-7317897997021414753, -XX:+HeapDumpOnOutOfMemoryError, -XX:HeapDumpPath=data, -XX:ErrorFile=logs/hs_err_pid%p.log, -Xlog:gc*,gc+age=trace,safepoint:file=logs/gc.log:utctime,pid,tags:filecount=32,filesize=64m, -Djava.security.manager=allow, --add-modules=jdk.incubator.vector, -Djava.util.concurrent.ForkJoinPool.common.threadFactory=org.opensearch.secure_sm.SecuredForkJoinWorkerThreadFactory, -Dclk.tck=100, -Djdk.attach.allowAttachSelf=true, -Djava.security.policy=/usr/share/opensearch/config/opensearch-performance-analyzer/opensearch_security.policy, --add-opens=jdk.attach/sun.tools.attach=ALL-UNNAMED, -Dopensearch.cgroups.hierarchy.override=/, -XX:MaxDirectMemorySize=536870912, -Dopensearch.path.home=/usr/share/opensearch, -Dopensearch.path.conf=/usr/share/opensearch/config, -Dopensearch.distribution.type=tar, -Dopensearch.bundled_jdk=true]

-Djava.security.manager=allow
-Djava.security.policy=/usr/share/opensearch/config/opensearch-performance-analyzer/opensearch_security.policy

### opensearch_security.policy里面加了这几行，不知道是否有必要
    permission java.io.FilePermission "/usr/share/opensearch/plugins/helloworld/libs/-", "read";
    permission java.io.FilePermission "/usr/share/opensearch/plugins/helloworld/-", "read";
    permission java.lang.RuntimePermission "createClassLoader";
事实证明：
1、加在opensearch_security.policy中有用，加在plugin-security.policy中没用
2、加这两句就够，其余的大多可以不需要
permission java.security.AllPermission（没有的话，clojure的RT加载会报错）
java.lang.RuntimePermission "setContextClassLoader"（没有的话，在java中startNRepl时setContextClassLoader就会报错）

## java security manager有BUG
测试哪个policy文件起到作用，可以在里面加入一行 # 测试，看看启动时会不会有错误提示。
1、经测试，opensearch_security.policy和plugin-security.policy在opensearch启动时都在读取
2、在opensearch_security.policy中写permission java.security.AllPermission;
在plugin-security.policy中写java.lang.RuntimePermission "setContextClassLoader"，可以。反过来不行。删除plugin-security.policy中的java.lang.RuntimePermission "setContextClassLoader"，系统正常运行。
3、似乎HelloWorldPlugin类的static代码执行时，只有opensearch_security.policy中的才起作用，plugin-security.policy中的设置还不起作用。

去掉static代码后，在执行prepareRequest时，报错java.security.AccessControlException: access denied ("java.lang.RuntimePermission" "getClassLoader")，把plugin-security.policy设置成grant {
    permission java.lang.RuntimePermission "getClassLoader";
    permission java.security.AllPermission;
};
这样也没有用。似乎plugin-security.policy虽然被读取，但完全没有生效，只有设置在全局策略才有用

虽然 OpenSearch 启动时会读取并验证 plugin-security.policy 的语法（你改错文件它就报错），但在实际的运行时权限检查（Runtime Check）中，它并没有把这个文件里的权限真正合并到 JVM 的 SecurityManager 中。

这可能是该版本 OpenSearch Docker 镜像的一个 bug，或者是其内部类加载器实现的差异（没有将 PluginClassLoader 的 ProtectionDomain 正确绑定到策略）。

## 查询opensearch github源代码，发现所有的plugin-descriptor.properties都写java.version=11
把build.gradle中languageVersion = JavaLanguageVersion.of(21)改为11
plugin-descriptor.properties中也指定11
gradle重新编译后尝试，没有用

## 最终发现
即便我的插件拥有权限，但报错依然发生，因为：

发起请求的线程（通常是 OpenSearch 的 Netty 网络线程）没有该权限，而你的插件代码只是在这个线程上执行。

Java 的安全检查会检查整个调用栈：

Netty 线程 -> 2. Security Filter -> 3. 你的插件代码
当调用 Thread.getContextClassLoader() 时，JVM 会倒序检查栈上的每一层代码是否都有权限。如果底层的 Netty 线程没有这个权限，即使我的插件有，检查也会失败。

解决方案：使用 AccessController.doPrivileged
要解决这个问题，你需要在 Java 代码中将“敏感操作”包裹在 AccessController.doPrivileged 块中。这告诉 JVM：“忽略调用栈下面的权限，相信我（当前插件）拥有权限。”

用AccessController.doPrivileged修改loadClojureScriptInDev函数之后，
运行通过。
### java security manager机制没有问题，只是需要用AccessController.doPrivileged来包裹。

# 实践证明opensearch插件的依赖路径是插件根目录，而不是libs目录。
无论对于2.17.0，还是对于2.19.4。

# plugin-security.policy中一般会给予最大权限
以下来自 asset-management插件，供参考
grant {
  permission java.net.SocketPermission "*:*", "connect,resolve";
  permission java.lang.RuntimePermission "getClassLoader";
  permission java.lang.RuntimePermission "createClassLoader";
  permission java.lang.RuntimePermission "setContextClassLoader";
  permission java.lang.RuntimePermission "closeClassLoader";
  permission java.lang.RuntimePermission "accessDeclaredMembers";
  permission java.lang.reflect.ReflectPermission "suppressAccessChecks";
  permission java.lang.RuntimePermission "defineClass";
  permission java.io.FilePermission "<<ALL FILES>>", "read,write,delete,execute";
  permission java.lang.RuntimePermission "accessClassInPackage.com.sun.jndi.ldap"; 
};

## core__init.class找不到问题
不是cloujre的jar包坏掉，而是类加载器上下文不匹配
Clojure 的命名空间加载依赖「当前线程的上下文类加载器」，而 OpenSearch 插件的类加载器可能未被设置为线程上下文加载器。
解决方法是：

// 安全的写法：临时设置 + 强制还原
ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
ClassLoader pluginClassLoader = this.getClass().getClassLoader(); // 插件类加载器
try {
    // 仅在 try 块内将 TCCL 设置为插件类加载器
    Thread.currentThread().setContextClassLoader(pluginClassLoader);
    
    // 执行 Clojure 相关代码
    RT.var("clojure.core", "load-file").invoke("/usr/share/opensearch/plugins/helloworld/helloworldhandler.clj");
} catch (Exception e) {
    // 捕获并处理 Clojure 执行异常
    logger.error("Failed to load Clojure script", e);
} finally {
    // 无论是否异常，都必须还原原始 TCCL
    Thread.currentThread().setContextClassLoader(originalTccl);
}

## Clojure 能成功加载了，但执行 helloworldhandler.clj 时抛出 ClassNotFoundException: org.opensearch.client.NodeClient—— 这说明 Clojure 脚本在尝试引用 OpenSearch 的核心类，但 Clojure 的动态类加载器（DynamicClassLoader）无法找到这些类。
NodeClient 是 OpenSearch 的核心类，存在于 OpenSearch 核心包中，插件的 PluginClassLoader 能访问，但 Clojure 自己的 DynamicClassLoader 无法访问；
原因：Clojure 会创建独立的 DynamicClassLoader 来加载脚本，这个类加载器的「父加载器」不是 OpenSearch 的 PluginClassLoader，而是 JVM 的系统类加载器，因此找不到 OpenSearch 核心类。


Clojure 与 OpenSearch 类加载器的适配本身就很复杂，建议：
将 Clojure 脚本的逻辑与 OpenSearch 核心类解耦，只在 Java 层处理 OpenSearch 核心 API，再将结果传递给 Clojure；
示例：
java
运行
// Java 层：处理 OpenSearch 核心逻辑
NodeClient client = ...; // 获取 NodeClient 实例
// 将 client 作为参数传递给 Clojure 函数
Object clojureHandler = RT.var("helloworldhandler", "handle-request").invoke(client);
clojure
;; Clojure 层：只处理业务逻辑，不直接加载 OpenSearch 类
(ns helloworldhandler)
(defn handle-request [client]

## 建议将opensearch类封装到一个自定义java类中（类似springboot三层结构中的repo层），在clj中引用这个自定义类
这个方案的核心优势
彻底解决类加载问题：Clojure 只接触你自己的 Java 类（插件类加载器可访问），无需加载 OpenSearch 核心类；
符合分层设计思想：
Java 层（Repo）：负责与 OpenSearch 核心 API 交互，利用强类型和插件类加载器的优势；
Clojure 层：负责业务逻辑处理，专注于动态脚本的灵活性；
易于维护和调试：OpenSearch 核心操作集中在 Java 类中，便于调试和版本兼容；Clojure 脚本只处理业务，逻辑更清晰；
低侵入性：无需修改 Clojure 类加载器的底层逻辑，避免反射带来的兼容性风险。
四、注意事项
自定义 Java 类的包名：确保自定义类的包名在插件的类路径中（与插件主类同包或子包），Clojure 能通过 import 找到；
参数传递：尽量将 NodeClient、RestRequest 等核心对象在 Java 层处理好，再传递给 Clojure，避免 Clojure 操作这些对象；
异常处理：在 Java 封装类中捕获 OpenSearch 核心异常，返回友好的结果给 Clojure，避免异常穿透到脚本层难以排查。
总结
方案可行性：将 OpenSearch 核心类封装到自定义 Java 类中，Clojure 引用该类的思路完全可行，且是最优解；
核心原理：利用插件类加载器加载自定义 Java 类，隔离 Clojure 与 OpenSearch 核心类的直接交互，规避类加载冲突；
落地关键：自定义 Java 类封装所有 OpenSearch 核心操作，Clojure 仅调用该类的方法，参数通过 Java 层传递。

## 找不到ActionListener类的错
下载 opensearch-2.19.4.jar：
地址：https://repo1.maven.org/maven2/org/opensearch/opensearch/2.19.4/opensearch-2.19.4.jar
最终通过下载opensearch的jar包，解压后打开class文件，看到正确类名是
import org.opensearch.core.action.ActionListener;
./gradlew clean
./gradlew compileJava
./gradlew bundlePlugin

## 关于calva连接时的报错信息含义
如果服务真的退出了：当你用 Calva 连接时，报错应该是 ECONNREFUSED（连接被拒绝）。这就好比你要敲门，发现这家人根本没在家。
你现在的报错：ECONNRESET（连接被重置）。这说明有人在家，也给你开了门（TCP 连接建立了），但是聊了两句后发现“语言不通”（比如 Calva 说了句 Clojure 话，服务器听不懂），然后直接把门关上了（断开连接）。

## load-file加载文件的路径
是启动java时的当前目录，可以用
System.out.println(System.getProperty("user.dir"));获取到
经测试，该目录是 /usr/share/opensearch
注意load-file是加载文件，需要clj后缀，如果用完整路径，类似
String SCRIPT_PATH = "/usr/share/opensearch/plugins/helloworld/helloworldhandler.clj";
fn = loadClojureScriptInDev(SCRIPT_PATH);
如果用相对路径，类似 "plugins/helloworld/helloworldhandler.clj"


## RT.load加载文件时的路径
是启动java时的classpath，可以用 System.out.println(System.getProperty("java.class.path"));获取到
注意RT.load是加载命令空间名字，不要clj后缀，类似
fn = loadClojureScriptInProd("helloworldhandler")

## 切换load-file和RT.load
已经把这两种加载方式都做成了HelloWorldRestHandler中类中的static函数

如果是dev模式，需要修改clj文件后热更新，采用loadClojureScriptInDev函数，
在prepareRequest函数每次调用时都执行，把加载结果赋值给静态变量Fn。

如果是Prod模式，是在HelloWorldRestHandler中类初始化时执行一次命令空间加载，
后续哪怕再次执行，clojure一看到命令空间已注册，就会直接返回，不会再次加载。
具体是在static代码中执行loadClojureScriptInProd("helloworldhandler");
把加载结果赋值给静态变量Fn。后续在prepareRequest中调用时不必再加载，性能很好，
但是没有热更新能力，如果clj有变化，只能重启opensearch。

无论哪种方式，都让Fn指向了RT.var("helloworldhandler", "process-request")，即指向helloworldhandler命名空间中process-request函数，后续在prepareRequest函数中直接使用
fn.invoke(searchWrapper, params, callback);传递参数给该clojure函数即可。

## RT.load与RT.loadResourceScript
RT.loadResourceScript用法类似
RT.loadResourceScript("foo/bar/script.clj"):
它要求你提供文件名（含 .clj），并且它主要关注源码文件的加载，
不涉及加载编译后的 .class 文件。
RT.load优先寻找class文件进行加载，找不到的话才去找clj文件。
相比而言，这两者更类似，都与load-file大不相同。

## repl调试
在HelloWorldPlugin类中通过静态函数startNRepl()启动。
在插件初始化后启动，维持到openseach退出为止。
可以通过calva连接，然后导入各种类，通过静态变量nodeclient
执行opensearch查询，参考repltest.clj
nodeclient在HelloWorldPlugin类中定义，在第一次执行prepareRequest获得赋值。

## 编译生成class文件
repl中直接执行
  (set! *compile-path* ".")
  (compile 'helloworldhandler) 
之后，编译生成了class文件，但是是生成在/usr/share/opensearch目录下
改为 (set! *compile-path* "plugins/helloworld")再编译就好了

不需要在clj文件中定义:gen-class，也可以正常生成class文件。
区别在于这样生成的class文件，只能被RT.load加载。
如果加上:gen-class后生成的class文件，既可以通过RT.load加载（java找不到这个类），
也可以在java内以与java对象相同的方式来调用。
但即便加上:gen-class，本质上也只是套了一层壳，内部还是启动clojure环境来执行的。
加不加性能完全相同。

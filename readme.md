# 开发opensearch插件时使用clojure的三种方法

## 使用loadClojureScriptInDev
在开发阶段，在RestHandler类的prepareRequest函数中使用loadClojureScriptInDev函数。
里面基于load-file，每次都会重新加载clj文件（参数为带clj后缀的完整文件名）。
这样如果有代码更新，在下次访问endpoint时就会自动体现出来，实现热更新效果。
clj文件可以指定放在任何位置，默认放在插件目录下。

## 使用loadClojureScriptInProd
在生产环境，在RestHandler类的静态初始化代码中使用loadClojureScriptInProd函数。
里面基于RT.load，会在类初始化时，首先寻找编译好的class文件，把字节码加载到命名空间；
其次寻找clj文件，把它动态编译成字节码，加载到命名空间。
以后无论执行多少次，都是以字节码的执行效率。
这样效率最高，但是后续再执行RT.load，系统会查看命名空间，已经加载过的就直接返回，无法实现热更新。如果有改动，只能重启opensearch。
clj文件必须放在插件目录下（注意调用时参数为命名空间名字，不是clj文件名）。

如果需要把clj文件编译成class文件，可以在repl中直接执行
  (set! *compile-path* ".")
  (compile 'helloworldhandler) 
之后，编译生成了class文件，但是是生成在/usr/share/opensearch目录下
改为 (set! *compile-path* "plugins/helloworld")再编译就好了。
这样可以起到一定的加密效果。
参考《design.md》

## 使用startNRepl()启动repl服务
为方便调试，可以在HelloWorldPlugin类的静态初始化代码中启动一个nrepl服务，
然后通过calva来连接它，选择general类型，端口7888即可。
这个nrepl服务会在opensearch启动时的插件初始化阶段启动起来，直到opensearch退出才退出。

考虑到此时插件初始化还未完成，plugin-security.policy中定义的java sequrity policy还未生效，必须在opensearch_security.policy中给予permission java.security.AllPermission权限才能让nrepl服务正常执行。

nrepl的使用示例参考repltestWithNodeClient.clj和repltestWithSearchWrapper.clj。
前者通过静态变量，把prepareRequest中获得的nodeclient保存起来，在repl中通过它来访问opensearch。
后者通过调用java编写的GenericSearchWrapper类来访问opensearch。

当然还有一种方法，就是把startNRepl()放到HelloWorldPlugin类的createComponents方法中执行。
此时类初始化已经完毕。另外，从createComponents方法中还可以获得访问opensearch的client（类似于nodeclient）, ClusterService，threadPool等一些参数。代码类似：

import org.opensearch.client.Client;
import org.opensearch.cluster.service.ClusterService;
import org.opensearch.common.util.concurrent.ThreadPool;
import org.opensearch.common.component.ResourceWatcherService;
import org.opensearch.script.ScriptService;
import org.opensearch.common.xcontent.NamedXContentRegistry;
import org.opensearch.env.Environment;
import org.opensearch.env.NodeEnvironment;
import org.opensearch.common.io.stream.NamedWriteableRegistry;
import org.opensearch.index.IndexNameExpressionResolver;
import org.opensearch.indices.cache.query.IndicesQueryCache;
import org.opensearch.search.fetch.phase.SearchPhaseController;

import java.util.Collection;
import java.util.Collections;

    @Override
    public Collection<Object> createComponents(
            Client client, 
            ClusterService clusterService, 
            ThreadPool threadPool, 
            ResourceWatcherService resourceWatcherService, 
            ScriptService scriptService, 
            NamedXContentRegistry xContentRegistry, 
            Environment environment, 
            NodeEnvironment nodeEnvironment, 
            NamedWriteableRegistry namedWriteableRegistry, 
            IndexNameExpressionResolver indexNameExpressionResolver, 
            IndicesQueryCache indicesQueryCache, 
            SearchPhaseController searchPhaseController) {
        
        System.out.println("--- createComponents called ---");
        System.out.println("Client type: " + client.getClass().getName());

        // 在这里调用你的 nREPL 启动方法
        // startNRepl(); 
        
        // 在这里也可以把client等参数保存到静态变量中，供nrepl中使用。

        return Collections.emptyList();
    }
不过此时startNRepl()要加上AccessController.doPrivileged包裹，同时plugin-security.policy中也要增加一些权限。

如果使用docker，注意启动时要加入7888端口的对外映射，类似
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
注意此处使用-v参数把opensearch的数据和配置保存在容器外部，
执行前要确保opensearch-config目录下有相关的配置文件。
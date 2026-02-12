(comment
  ;; 设置编译路径，生成的 .class 文件会放在 plugins/helloworld 目录下
  (set! *compile-path* "plugins/helloworld")
  ;; (set! *source-path* "src/main/resources")
  ;; 编译 Clojure 脚本，生成 .class 文件，以便RT.load能加载
  (compile 'helloworldhandler)  

)

;; 在repl中调用searchWrapper类来访问opensearch，采用与真实场景同样的调用方式
;; 但是加了一层封装，把异步回调转换成了同步等待，方便在REPL中测试和调试

;; 导入类
(import 'org.sample.helloworld.HelloWorldPlugin)
(import 'org.sample.helloworld.GenericSearchWrapper)
(import 'org.sample.helloworld.ResultCallback)

(import 'java.util.concurrent.CountDownLatch)

;; 获取 client
(def my-client (HelloWorldPlugin/getClient))


(defn wrapped-callback
  [^ResultCallback original-callback]

  (reify ResultCallback
    ;; 成功回调：先打印日志，再执行原始回调
    (onSuccess [this json-result]
      (println "--- [Clojure Interceptor] Search Success ---")
      ;; 打印前 200 个字符，避免日志刷屏
      (println "Result Preview:" (subs json-result 0 (min 200 (count json-result))))
      (println "--------------------------------------------")

      ;; 关键：调用 Java 层原始的回调，通知发送 HTTP 响应
      (.onSuccess original-callback json-result))

    ;; 错误回调
    (onError [this e]
      (println "--- [Clojure Interceptor] Search Error ---")
      (println "Error Message:" (.getMessage e))
      (.onError original-callback e))))

(defn process-request [^GenericSearchWrapper wrapper params ^ResultCallback callback]

  (let
   ;; 1. 指定索引名称
   ;; Java 接口接收 List<String>，Clojure 的 vector ["movies"] 会自动转换
   [indices ["opensearch_dashboards_sample_data_logs"]

    ;; 2. 定义查询 DSL
    ;; 注意：因为我们在 Java 里使用了 QueryBuilders.wrapperQuery(queryJson)
    ;; 所以这里的 JSON 只需要是 query 对象本身，不需要外层的 "query": { ... }
    query-json "{ \"match_all\": {} }"
    ;; 3. 分页参数 (从请求参数中获取，或设置默认值)
    size (Integer/parseInt (get params "size" "20"))
    from (Integer/parseInt (get params "from" "0"))]

    ;; 4. 调用异步搜索方法
    ;; 所有参数准备好后，调用 Java wrapper
    (println "Indices:" indices)
    (println "Query JSON:" query-json)
    (println "Size:" size "From:" from)
    (.searchAsync wrapper indices query-json size from (wrapped-callback callback))))

;; 2. 定义专门供 REPL 调用的包装函数
(defn repl-process-request
  "阻塞式调用 process-request，用于在 REPL 中获取返回的 JSON"
  [wrapper params]
  (let [latch (CountDownLatch. 1)
        result-atom (atom nil)
        error-atom (atom nil)
        
        ;; 创建一个“假”的回调，捕获结果而不是发给 HTTP 客户端
        dummy-callback (reify ResultCallback
                          (onSuccess [this json]
                            (println "[REPL] Response received.")
                            (reset! result-atom json)
                            (.countDown latch))
                          
                          (onError [this e]
                            (println "[REPL] Error occurred:" (.getMessage e))
                            (reset! error-atom e)
                            (.countDown latch)))]

    ;; 调用原本的异步函数，传入我们伪造的回调
    ;; 注意：这里 process-request 的逻辑保持不变
    (process-request wrapper params dummy-callback)

    ;; 阻塞等待异步操作完成
    (println "[REPL] Waiting for result...")
    (.await latch 5 java.util.concurrent.TimeUnit/SECONDS)

    ;; 检查是否有错误
    (when @error-atom
      (throw @error-atom))

    ;; 返回 JSON 字符串
    @result-atom))

(comment
  ;; 现在你可以在 REPL 中使用 my-client 进行测试了 
  ;; 获取 client (如果还没获取的话)
  ;; 注意：如果你还没在浏览器访问过接口，这里会是 null
  my-client

  (def my-wrapper (GenericSearchWrapper. my-client))

  (def test-params {"size" "5" "from" "0"})

  ;; 调用包装函数（注意这里不需要传 callback，也不需要传 null）
  (def result-json (repl-process-request my-wrapper test-params))

  ;; 查看 JSON 结果
  (println result-json)

  )


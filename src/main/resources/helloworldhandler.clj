(ns helloworldhandler
  ;; 引入你的 Java 封装类
  (:import [org.sample.helloworld GenericSearchWrapper ResultCallback]))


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

;; 定义处理函数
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
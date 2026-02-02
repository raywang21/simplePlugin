;; 文件路径: /usr/share/opensearch/plugins/helloworld/helloworldhandler.clj

(ns helloworldhandler
  (:import [com.yourpackage.helloworld SearchWrapper ResultCallback]))

(defn process-request [^SearchWrapper wrapper params ^ResultCallback callback]

  (let [index-name (get params "index" "movies")
        user-name (get params "user" "unknown")]

    ;; 【关键改进】调用异步方法
    ;; 这里会立即返回，不会阻塞线程
    (.searchAsync wrapper index-name "user" user-name callback)))

;; 注意：我们甚至不需要在 Clojure 里做数据处理了
;; 如果需要处理数据，可以这样做：
;; (.searchAsync wrapper index-name "user" user-name 
;;              (reify ResultCallback
;;                (onSuccess [this json] 
;;                   ;; 在这里用 Clojure 处理 json 字符串
;;                   ;; 然后调用真正的 callback
;;                   (callback.onSuccess (process-json json)))
;;                (onError [this e] (callback.onError e))))
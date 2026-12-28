package dev.oganesson.intelligence

import android.content.Context

/** Persist only a status enum. No screenshot bytes, paths, pixels or text. */
object AssistBackdropDiagnostics {
    private fun preferences(context:Context)=context.applicationContext.getSharedPreferences("og_assist_optics_status",Context.MODE_PRIVATE)
    fun set(context:Context,status:AssistBackdropStatus){preferences(context).edit().putString("status",status.name).apply()}
    fun get(context:Context):AssistBackdropStatus=runCatching{AssistBackdropStatus.valueOf(preferences(context).getString("status","NEVER")?:"NEVER")}.getOrDefault(AssistBackdropStatus.NEVER)
    fun label(status:AssistBackdropStatus):String=when(status){
        AssistBackdropStatus.NEVER->"まだ試していません"
        AssistBackdropStatus.OFF->"背景画像の利用はOFF"
        AssistBackdropStatus.SYSTEM_DISABLED->"Android側で画面画像の利用が無効"
        AssistBackdropStatus.CONTEXT_DISABLED->"Android側で画面テキスト／コンテキストの利用が無効"
        AssistBackdropStatus.NOT_REQUESTED->"この起動経路は画面画像を要求していません。アプリ内のOg起動を試してください。"
        AssistBackdropStatus.CONTEXT_NOT_REQUESTED->"この起動経路は画面コンテキストを要求していません。アプリ内のOg起動を試してください。"
        AssistBackdropStatus.WAITING->"OSからの背景画像を待機"
        AssistBackdropStatus.RECEIVED->"背景画像を受信済み（GPU描画成功とは別）"
        AssistBackdropStatus.NO_IMAGE->"OSが画像を提供しませんでした"
        AssistBackdropStatus.TIMEOUT->"背景画像の応答なし"
        AssistBackdropStatus.INCOMPATIBLE->"画面と画像の縦横比が不一致"
        AssistBackdropStatus.ACTIVITY_FALLBACK->"標準音声セッション未接続（互換起動）"
    }
}

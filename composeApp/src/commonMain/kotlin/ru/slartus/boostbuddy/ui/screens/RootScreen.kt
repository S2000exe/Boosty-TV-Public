package ru.slartus.boostbuddy.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import ru.slartus.boostbuddy.components.RootComponent
import ru.slartus.boostbuddy.components.RootViewAction
import ru.slartus.boostbuddy.components.observeAction
import ru.slartus.boostbuddy.components.settings.SettingsComponent
import ru.slartus.boostbuddy.ui.common.QrDialog
import ru.slartus.boostbuddy.ui.screens.blog.BlogScreen
import ru.slartus.boostbuddy.ui.screens.blog.VideoTypeDialogView
import ru.slartus.boostbuddy.ui.screens.filter.FilterDialogView
import ru.slartus.boostbuddy.ui.screens.main.LogoutDialogView
import ru.slartus.boostbuddy.ui.screens.main.MainScreen
import ru.slartus.boostbuddy.ui.screens.pairsend.PairSendScreen
import ru.slartus.boostbuddy.ui.screens.post.PostScreen
import ru.slartus.boostbuddy.ui.screens.qrlogin.QrLoginScreen
import ru.slartus.boostbuddy.ui.common.isTvPlatform
import ru.slartus.boostbuddy.ui.theme.AppTheme
import ru.slartus.boostbuddy.ui.tv.TvSubscriptionsScreen
import ru.slartus.boostbuddy.ui.tv.TvPostScreen
import ru.slartus.boostbuddy.ui.tv.TvSettingsPanel
import ru.slartus.boostbuddy.ui.tv.TvPanel
import ru.slartus.boostbuddy.ui.tv.TvAction


@Composable
fun RootScreen(component: RootComponent, modifier: Modifier = Modifier) {
    val state by component.viewStates.subscribeAsState()
    val dialogSlot by component.dialogSlot.subscribeAsState()
    val snackState = remember { SnackbarHostState() }

    AppTheme(state.appSettings.isDarkMode) {
        WindowInsetsBox {
            Children(
                stack = component.stack,
                modifier = modifier,
                animation = stackAnimation(fade()),
            ) {
                when (val child = it.instance) {
                    is RootComponent.Child.AuthChild -> AuthScreen(child.component)
                    is RootComponent.Child.MainChild -> MainScreen(child.component)
                    is RootComponent.Child.HistoryChild -> HistoryScreen(child.component)
                    is RootComponent.Child.SubscribesChild -> if (isTvPlatform()) {
                        TvSubscriptionsScreen(child.component) { component.onBackClicked(0) }
                    } else {
                        SubscribesScreen(child.component)
                    }
                    is RootComponent.Child.BlogChild -> BlogScreen(child.component)
                    is RootComponent.Child.VideoChild -> VideoScreen(child.component)
                    is RootComponent.Child.PostChild -> if (isTvPlatform() && child.selectedVideoId != null) {
                        TvPostScreen(child.component, child.selectedVideoId, child.onBack)
                    } else {
                        PostScreen(child.component)
                    }
                    is RootComponent.Child.QrLoginChild -> QrLoginScreen(child.component)
                    is RootComponent.Child.PairSendChild -> PairSendScreen(child.component)
                }
            }

            dialogSlot.child?.instance?.also { dialogComponent ->
                when (dialogComponent) {
                    is RootComponent.DialogChild.Error -> ErrorDialogView(
                        error = dialogComponent.message,
                        onDismissClicked = component::onDialogDismissed,
                    )

                    is RootComponent.DialogChild.AppSettings -> SettingsDialogView(
                        component = dialogComponent.component,
                        onDismissClicked = component::onDialogDismissed,
                    )

                    RootComponent.DialogChild.SupportAuthor -> SupportAuthorDialog(component::onDialogDismissed)

                    is RootComponent.DialogChild.Logout -> if (isTvPlatform()) {
                        TvPanel("Выйти из аккаунта?", component::onDialogDismissed) {
                            TvAction("Выйти", dialogComponent.component::onAcceptClicked)
                            TvAction("Отмена", dialogComponent.component::onCancelClicked)
                        }
                    } else LogoutDialogView(
                        modifier = Modifier,
                        onDismissClicked = component::onDialogDismissed,
                        onAcceptClicked = dialogComponent.component::onAcceptClicked,
                        onCancelClicked = dialogComponent.component::onCancelClicked,
                    )

                    is RootComponent.DialogChild.Qr -> QrDialog(
                        title = dialogComponent.title,
                        url = dialogComponent.url,
                        onDismiss = component::onDialogDismissed,
                    )

                    is RootComponent.DialogChild.VideoType -> {
                        VideoTypeDialogView(
                            modifier = Modifier,
                            component = dialogComponent.component
                        )
                    }

                    is RootComponent.DialogChild.Filter -> {
                        FilterDialogView(
                            component = dialogComponent.component,
                            onDismissClicked = component::onDialogDismissed,
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackState,
                Modifier.fillMaxWidth().align(Alignment.BottomCenter)
            )

            component.observeAction { action ->
                when (action) {
                    is RootViewAction.ShowSnackBar -> snackState.showSnackbar(
                        message = action.message,
                        withDismissAction = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun WindowInsetsBox(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Column(modifier) {
        Box(Modifier.weight(1f)) {
            content()
        }

        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDialogView(
    component: SettingsComponent,
    onDismissClicked: () -> Unit,
) {
    if (isTvPlatform()) {
        TvSettingsPanel(component, onDismissClicked)
        return
    }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true
    )
    ModalBottomSheet(
        modifier = Modifier,
        onDismissRequest = { onDismissClicked() },
        sheetState = sheetState
    ) {
        SettingsScreen(component)
    }
}

@Composable
private fun ErrorDialogView(
    error: String,
    onDismissClicked: () -> Unit,
) {
    var isDialogOpen by remember { mutableStateOf(true) }
    if (isDialogOpen) {
        AlertDialog(
            onDismissRequest = {
                isDialogOpen = false
                onDismissClicked()
            },
            confirmButton = {
                Button(onClick = {
                    isDialogOpen = false
                    onDismissClicked()
                }) {
                    Text("OK")
                }
            },
            title = { Text("Произошла ошибка") },
            text = { Text(error) },
        )
    }
}

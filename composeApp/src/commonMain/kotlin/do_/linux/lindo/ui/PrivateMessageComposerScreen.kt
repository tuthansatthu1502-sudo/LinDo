package do_.linux.lindo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoComposerCopy
import do_.linux.lindo.core.copy.LinDoMessagesCopy
import do_.linux.lindo.ui.components.LinDoIcons

/**
 * Extracted elastic private-message composer (`LD-152`):
 * - Fixed compact top header block (optional status banner + recipients + subject)
 * - Elastic middle `LinDoMarkdownWorkbench` (`Modifier.weight(1f)` + `fillAvailableHeight = true`)
 *   so editor/preview fills available height instead of a hardcoded `180.dp` box and scrolls internally
 * - Opaque sticky bottom safe-area CTA bar (`navigationBarsPadding().imePadding()`) so text-selection
 *   handles inside the editor can never cover the `发送私信` primary button.
 */
@Composable
internal fun PrivateMessageComposerPane(
    recipient: String,
    onRecipientChange: (String) -> Unit,
    pmTitle: String,
    onTitleChange: (String) -> Unit,
    pmBody: String,
    onBodyChange: (String) -> Unit,
    statusMsg: String?,
    statusIsError: Boolean,
    isSending: Boolean,
    isUploading: Boolean,
    onUploadingChange: (Boolean) -> Unit,
    uploadController: MarkdownUploadController,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    var pmSubmitAttempted by remember { mutableStateOf(false) }
    val recipientFocus = remember { FocusRequester() }
    val pmTitleFocus = remember { FocusRequester() }
    val pmBodyFocus = remember { FocusRequester() }
    val missingRecipient = recipient.isBlank()
    val missingPmTitle = pmTitle.isBlank()
    val missingPmBody = pmBody.isBlank()
    val errDividerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.72f)
    val pmHasUnfinishedUpload = hasUnfinishedUploadPlaceholder(pmBody)

    Column(modifier = modifier.fillMaxSize().testTag("pm_composer_pane")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) {
            if (statusMsg != null) {
                LinDoFeedbackRow(
                    message = statusMsg,
                    state = if (statusIsError) LinDoMascotState.NetworkError else LinDoMascotState.Success,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            ComposerTextInput(
                value = recipient,
                onChange = onRecipientChange,
                placeholder = LinDoMessagesCopy.PM_RECIPIENTS_PLACEHOLDER.text,
                enabled = !isSending,
                focusRequester = recipientFocus,
                errorHint = if (pmSubmitAttempted && missingRecipient) LinDoComposerCopy.REQUIRED_FIELD_HINT.text else null
            )
            HorizontalDivider(
                thickness = if (pmSubmitAttempted && missingRecipient) 0.9.dp else 0.5.dp,
                color = if (pmSubmitAttempted && missingRecipient) errDividerColor else palette.hairline
            )
            ComposerTextInput(
                value = pmTitle,
                onChange = onTitleChange,
                placeholder = LinDoMessagesCopy.PM_SUBJECT_PLACEHOLDER.text,
                enabled = !isSending,
                title = true,
                focusRequester = pmTitleFocus,
                errorHint = if (pmSubmitAttempted && missingPmTitle) LinDoComposerCopy.REQUIRED_TITLE_HINT.text else null
            )
            HorizontalDivider(
                thickness = if (pmSubmitAttempted && missingPmTitle) 0.9.dp else 0.5.dp,
                color = if (pmSubmitAttempted && missingPmTitle) errDividerColor else palette.hairline
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .testTag("pm_composer_editor_region")
        ) {
            LinDoMarkdownWorkbench(
                rawValue = pmBody,
                onRawValueChange = onBodyChange,
                placeholder = LinDoMessagesCopy.PM_BODY_PLACEHOLDER.text,
                enabled = !isSending,
                onUploadingChange = onUploadingChange,
                uploadController = uploadController,
                fillAvailableHeight = true,
                validationHint = if (pmSubmitAttempted && missingPmBody) LinDoComposerCopy.REQUIRED_BODY_HINT.text else null,
                validationError = pmSubmitAttempted && missingPmBody,
                externalFocusRequester = pmBodyFocus,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.cardSurface)
                .navigationBarsPadding()
                .imePadding()
                .testTag("pm_composer_bottom_bar")
        ) {
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                LinDoPrimaryButton(
                    label = LinDoMessagesCopy.PM_SEND_BUTTON.text,
                    busy = isSending,
                    busyLabel = LinDoCommonCopy.SENDING.text,
                    leadingIcon = LinDoIcons.Send,
                    enabled = !isSending && !isUploading && !pmHasUnfinishedUpload,
                    onClick = {
                        if (!isSending && !isUploading && !pmHasUnfinishedUpload) {
                            if (missingRecipient || missingPmTitle || missingPmBody) {
                                pmSubmitAttempted = true
                                when {
                                    missingRecipient -> runCatching { recipientFocus.requestFocus() }
                                    missingPmTitle -> runCatching { pmTitleFocus.requestFocus() }
                                    missingPmBody -> runCatching { pmBodyFocus.requestFocus() }
                                }
                                return@LinDoPrimaryButton
                            }
                            onSubmit()
                        }
                    }
                )
            }
        }
    }
}

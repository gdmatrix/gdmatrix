/* assistant.js */

function onAssistantKeyUp(event)
{
  var text = PF("assistantTextarea").getJQ().val().trim();
  if (event.key === "Enter" && !event.shiftKey && text.length > 0)
  {
    let inProgress = isInProgress();
    if (!inProgress)
    {
      var sendButton = PF("assistantSendButton");
      sendButton.jq.click();
    }
  }
  else
  {
    updateAssistantButtons();
  }
}

function onAssistantKeyDown(event)
{
  if(event.key === "Enter" && !event.shiftKey)
  {
    event.preventDefault();
  }
}

function updateAssistantButtons()
{
  let textareaWidget = PF("assistantTextarea");
  let sendButton = PF("assistantSendButton");
  let interruptButton = PF("assistantInterruptButton");
  let uploadButton = PF("assistantUploadButton");

  if (!textareaWidget || !sendButton || !interruptButton || !uploadButton) return;

  let text = PF("assistantTextarea").getJQ().val().trim();
  let inProgress = isInProgress();

  if (inProgress)
  {
    sendButton.disable();
    uploadButton.disable();
  }
  else
  {
    if (text.length === 0)
    {
      sendButton.disable();
    }
    else
    {
      sendButton.enable();
    }
    uploadButton.enable();
    sendButton.jq.show();
    interruptButton.jq.hide();
  }
}

function tryUpdateAssistantButtons(retries)
{
  if (window.PrimeFaces && PrimeFaces.widgets
      && PrimeFaces.widgets["assistantTextarea"]
      && PrimeFaces.widgets["assistantSendButton"]
      && PrimeFaces.widgets["assistantInterruptButton"]
      && PrimeFaces.widgets["assistantUploadButton"])
  {
    updateAssistantButtons();
  }
  else if (retries > 0)
  {
    setTimeout(function() { tryUpdateAssistantButtons(retries - 1); }, 100);
  }
}

function createMessage(role, markdown = "")
{
  let icon;
  switch (role)
  {
    case "USER": icon = "pi pi-user"; break;
    case "AI": icon = "mi-outlined mi-smart-toy"; break;
    case "TOOL_EXECUTION_REQUEST": icon = "pi pi-cog"; break;
    case "TOOL_EXECUTION_RESULT": icon = "pi pi-cog"; break;
    default: icon = "pi pi-cog"; break;
  }

  let roleLabel = role;
  if (role === "AI" || role === "TOOL_EXECUTION_REQUEST") 
    roleLabel = aiLabel || role;
  else if (role === "USER") 
    roleLabel = userLabel || role;

  const itemElem = document.createElement("li");
  itemElem.innerHTML =
  `
    <div class="flex m-2 mb-4 message ${role}">
      <div class="flex-grow-0">
        <div class="avatar">
          <span class="${icon}" />
        </div>
      </div>
      <div class="flex-grow-1 flex flex-column ml-2 overflow-x-hidden">
        <div>
          <span class="role">${roleLabel}</span>
        </div>
        <div class="content mt-1">
          <div class="markdown hidden">${markdown}</div>
          <div class="html">${markdownToHtml(markdown, false)}</div>
        </div>
      </div>
    </div>
  `;
  return itemElem;
}

function showDots()
{
  const dotsElem = document.querySelector(".message_list .dot-typing");
  if (dotsElem) dotsElem.classList.remove("invisible");
}

function hideDots()
{
  const dotsElem = document.querySelector(".message_list .dot-typing");
  if (dotsElem) dotsElem.classList.add("invisible");
}

function isInProgress()
{
  let dotsElem = document.querySelector(".message_list .dot-typing");
  let inProgress = dotsElem && !dotsElem.classList.contains("invisible");
  return inProgress;
}

function setLinkTarget(htmlElem)
{
  const links = htmlElem.querySelectorAll("a");
  for (let link of links)
  {
    link.target = "_blank";
  }
}

function fileToBase64(file) 
{
  return new Promise((resolve, reject) => 
  {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = error => reject(error);
    reader.readAsDataURL(file);
  });
}

async function assistantPaste(event)
{
  console.info(event);
  const items = (event.clipboardData || event.originalEvent.clipboardData).items;

  for (const item of items) 
  {
    if (item.type.indexOf("image") === 0)
    {
      const pastedFile = item.getAsFile();
      console.info(pastedFile);
      let base64 = await fileToBase64(pastedFile);
      uploadImage([{ name: 'image', value: base64 }]);
      break;
    }
  }
}

function sendMessage()
{
  /* If the bar is in floating mode, open it half so the conversation remains
  visible. */
  expandIfMinimized();
  
  let urlElem = document.getElementById("mainform:page_url");
  urlElem.value = document.location.href;
  
  let listElem = getMessageList();
  let textarea = PF("assistantTextarea").getJQ();
  let text = textarea.val().trim();

  let fileName = document.querySelector(".attached_filename").textContent;
  let docId = document.querySelector(".attached_docid").textContent;
  let contentId = document.querySelector(".attached_contentid").textContent;
  if (docId && contentId)
  {
    const origin = document.location.origin;
    const docUrl = origin + "/documents/" + contentId;
    if (fileName.endsWith(".png") || fileName.endsWith(".jpg"))
    {
      text += "\n[![image " + docId + "](" + docUrl + ")](" + docUrl + ")";      
    }
    else
    {
      text += "\n(docId: [" + docId + "](" + docUrl + "))";
    }
  }

  textarea.val(text);

  let sendButton = PF("assistantSendButton");
  sendButton.jq.hide();

  let interruptButton = PF("assistantInterruptButton");
  interruptButton.jq.show();

  let uploadButton = PF("assistantUploadButton");
  uploadButton.disable();

  let itemElem = createMessage("USER", text);
  listElem.appendChild(itemElem);

  showDots();

  scrollMessages();
  setTimeout(() => textarea.val(""), 0);
}

async function showResponse(threadId)
{
  // no conversation on screen (setup view, thread editor)
  if (!document.querySelector(".message_list")) return;

  if (!window.assistantListening)
  {
    window.assistantListening = true;
    readResponse(threadId);
  }
}

async function readResponse(threadId)
{
  const listElem = getMessageList();
  if (!listElem) return;

  let response = await fetch("/stream/" + threadId);
  let queue = await response.json();
  let end = false;

  let markdownElem;
  let htmlElem;

  let aiMessageElem = listElem.querySelector(":scope > li:last-child .message.AI");
  if (aiMessageElem)
  {
    markdownElem = aiMessageElem.querySelector(".markdown");
    htmlElem = aiMessageElem.querySelector(".html");
  }

  for (var item of queue)
  {
    if (item === 0) // end streaming
    {
      window.assistantListening = false;
      end = true;
      hideDots();
      updateAssistantButtons();
    }
    else if (item === 1) // clear messages
    {
      listElem.innerHTML = "";
    }
    else if (typeof item === "string") // tokens from streaming
    {
      if (!aiMessageElem)
      {
        var itemElem = createMessage("AI");
        listElem.appendChild(itemElem);
        aiMessageElem = itemElem.querySelector(".message");
        markdownElem = itemElem.querySelector(".markdown");
        htmlElem = itemElem.querySelector(".html");
      }
      markdownElem.textContent += item;
      htmlElem.innerHTML = markdownToHtml(markdownElem.textContent, true);
      setLinkTarget(htmlElem);
      scrollMessages();
    }
    else if (typeof item === "object") // message
    {
      console.info(item);
      if (htmlElem && htmlElem.textContent?.length === 0)
      {
        // previous AI message is empty, remove it.
        let itemElem = aiMessageElem.parentElement;
        if (itemElem?.parentElement) itemElem.parentElement.removeChild(itemElem);
      }
      const type = item.type;
      let text = item.text;
      let toolExecutionRequests = item.toolExecutionRequests;

      if (type === "AI")
      {
        // show tool execution request
        if (toolExecutionRequests && toolExecutionRequests.length > 0)
        {
          let json = JSON.stringify(
          {
            type: "AI",
            toolExecutionRequests: toolExecutionRequests 
          }, null, 2);
          let itemElem = createMessage("TOOL_EXECUTION_REQUEST", 
            "```json\n" + json + "\n```");
          listElem.appendChild(itemElem);
        }
        else if (item.userInfo)
        {
          let itemElem = createMessage("TOOL_EXECUTION_REQUEST", 
            "*" + item.userInfo + "*");
          listElem.appendChild(itemElem);
        }
        else if (item.toolName)
        {
          let toolMessage = "*" + callToolLabel + " " + item.toolName + "*";
          let itemElem = createMessage("TOOL_EXECUTION_REQUEST", toolMessage);
          listElem.appendChild(itemElem);
        }
      }
      
      if (type === "TOOL_EXECUTION_RESULT")
      {
        text = "```json\n" + JSON.stringify(item, null, 2) + "\n```";
      }
      else if (type === "ACTION")
      {
        console.info("ACTION", item.text);
        eval(item.text);
        if (!aiDebugEnabled) continue;
        text = "```json\n" + item.text + "\n```";
      }
      var itemElem = createMessage(type, text);
      listElem.appendChild(itemElem);
      if (type === "AI")
      {
        aiMessageElem = itemElem.querySelector(".message");
        markdownElem = itemElem.querySelector(".markdown");
        htmlElem = itemElem.querySelector(".html");
        setLinkTarget(htmlElem);
      }
      else if (type === "USER")
      {
        htmlElem = itemElem.querySelector(".html");
        setLinkTarget(htmlElem);        
      }
      scrollMessages();
    }
  }

  if (!end)
  {
    setTimeout(() => readResponse(threadId), 0);
  }
}

function markdownToHtml(text, showThinking = true)
{
  let html = "";
  let index = text.lastIndexOf("<think>");
  if (index !== -1)
  {
    let think = "";
    let message = "";

    let index2 = text.lastIndexOf("</think>");
    if (index2 !== -1 && index2 > index)
    {
      think = text.substring(index + 7, index2);
      message = text.substring(index2 + 8);
    }
    else
    {
      think = text.substring(index + 7);
    }
    if (showThinking && think.trim().length > 0 && message.trim().length === 0)
    {
      if (!aiDebugEnabled) 
      {
        // show only last word
        index = think.lastIndexOf(" ");
        think = index !== -1 ? think.substring(index + 1) : think;
      }
      html = `<p class='think'><b>${thinkingLabel}:</b> ${think}</p>`;
    }
    else
    {
      html = markdown.render(message);
    }
  }
  else
  {
    html = markdown.render(text);
  }
  return html;
}

// State kept in the body
function setThreadsPanelOpen(open)
{
  document.body.classList.toggle("threads-open", open);
  document.body.classList.toggle("threads-closed", !open);
  fitAssistantButtons(); // the threads button is shown or hidden
}

function showThreadsPanel()
{
  setThreadsPanelOpen(true);
  return false;
}

function closeThreadsPanel()
{
  setThreadsPanelOpen(false);
  return false;
}

// the threads panel floats over the conversation when the assistant is
// narrower than 700px (@container in assistant.css): close it after choosing
function endThreadsPanel()
{
  var container = document.querySelector(".assistant_container");
  if (container && container.clientWidth < 700) closeThreadsPanel();
}

function getMessageList()
{
  let messageList = document.querySelector(".message_list");
  if (!messageList) return;
  let listElem = messageList.firstElementChild;
  if (!listElem)
  {
    listElem = document.createElement("ul");
    listElem.className = "list-none pl-0";
    messageList.appendChild(listElem);

    const dotsElem = document.createElement("div");
    dotsElem.className = "dot-typing invisible";
    messageList.appendChild(dotsElem);
  }
  return listElem;
}

function scrollMessages()
{
  let elem = document.querySelector(".message_list");
  if (elem)
  {
    elem.scrollTop = elem.scrollHeight;
  }
}

/*
 * Window size menu (wsm-*, mirar assistant_bar.xhtml)
 * Added/moved these functions from the header because assistant_bar.xhtml
 * is used in both pf_web (nouweb) and pf_app (actual) where
 * setAssistantPanel and rememberAssistantChoice don't exist. The "guard typeof"
 * is there to prevent breaking the current/intra website (pf_app)
 */
function changeWindowSize(size)
{
  if (typeof setAssistantPanel === "function")
  {
    setAssistantPanel(size);
    // Minimized by the user: content pages will not open it
    rememberAssistantChoice(size === "min" ? "min" : null);
  }

  updateWsmSelection(size);
  
  if (window.PF && PrimeFaces.widgets["wsmOverlay"])
  {
    closeWsm();
  }
}

function updateWsmSelection(size)
{
  document.querySelectorAll(".wsm-item").forEach(function(item)
  {
    item.classList.toggle("wsm-selected", item.dataset.size === size);
    item.setAttribute("aria-pressed", item.dataset.size === size);
  });
}

// opened with the keyboard
function onWsmShow()
{
  const button = document.querySelector(".wsm-toggle-btn");
  button.setAttribute("aria-expanded", "true");
  if (document.activeElement === button)
  {
    document.querySelector(".wsm-item.wsm-selected").focus();
  }
}

function onWsmHide()
{
  document.querySelector(".wsm-toggle-btn").setAttribute("aria-expanded", "false");
}

// the focus goes to the button
function closeWsm()
{
  const focusInside = document.activeElement.closest(".wsm-list");
  PF("wsmOverlay").hide();
  if (focusInside) document.querySelector(".wsm-toggle-btn").focus();
}

function onWsmKeyDown(event)
{
  const items = [...document.querySelectorAll(".wsm-item")];
  const step = { ArrowDown: 1, ArrowUp: -1 }[event.key];
  if (step)
  {
    event.preventDefault();
    const index = items.indexOf(document.activeElement) + step;
    items[(index + items.length) % items.length].focus();
  }
  else if (event.key === "Escape" || event.key === "Tab")
  {
    event.preventDefault();
    closeWsm();
  }
}

function getAssistantSize()
{
  var match = document.body.className.match(/\basst-(min|half|full)\b/);
  return match ? match[1] : "min";
}

// Re-aply currentSelection
function syncWsmSelection()
{
  updateWsmSelection(getAssistantSize());
}

function expandIfMinimized()
{
  if (document.body.classList.contains("asst-min"))
  {
    changeWindowSize("half");
  }
}

// Bars marked with .fit_buttons: their .fit_text buttons show only the icon
// (the icon button of the theme) when the bar does not fit
var fitButtonsObserver;

function fitAssistantButtons()
{
  for (let bar of document.querySelectorAll(".fit_buttons"))
  {
    const buttons = bar.querySelectorAll(".fit_text");
    buttons.forEach(button => setIconOnly(button, false));
    if (barOverflows(bar)) buttons.forEach(button => setIconOnly(button, true));
  }
}

// out of its container (a floating bar grows outside it) or overflowing inside
function barOverflows(bar)
{
  const outer = bar.parentElement.getBoundingClientRect();
  const rect = bar.getBoundingClientRect();
  return rect.left < outer.left - 1 || rect.right > outer.right + 1 ||
    [bar, ...bar.children].some(elem => elem.scrollWidth > elem.clientWidth + 1);
}

function setIconOnly(button, iconOnly)
{
  button.classList.toggle("ui-button-icon-only", iconOnly);
  button.classList.toggle("ui-button-text-icon-left", !iconOnly);
}

// measured again when their container changes its size and after each ajax
// request (the bars are repainted)
function observeAssistantButtons()
{
  if (fitButtonsObserver) fitButtonsObserver.disconnect();
  else fitButtonsObserver = new ResizeObserver(fitAssistantButtons);
  document.querySelectorAll(".fit_buttons").forEach(
    bar => fitButtonsObserver.observe(bar.parentElement));
}

$(function ()
{
  observeAssistantButtons();
  $(document).on("pfAjaxComplete", observeAssistantButtons);
  if (document.fonts) document.fonts.ready.then(fitAssistantButtons);
});

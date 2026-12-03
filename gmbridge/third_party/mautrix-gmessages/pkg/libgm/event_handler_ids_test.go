package libgm

// LightDecoder patch h: ids the phone sends only in nested fields are read.

import (
	"testing"

	"go.mau.fi/mautrix-gmessages/pkg/libgm/gmproto"
)

func TestIDsInNestedFieldsAreRead(t *testing.T) {
	// A new message and its conversation, as the phone sends them since about November 2026.
	nestedMsg := &gmproto.Message{
		AnotherMessageID:  &gmproto.AnotherMessageID{MessageID: "msg-1"},
		SomeKindOfGroupID: &gmproto.SomeKindOfGroupID{ConversationID: "conv-1"},
	}
	nestedConv := &gmproto.Conversation{
		SomeKindOfGroupID:      &gmproto.SomeKindOfGroupID{ConversationID: "conv-1"},
		LatestMessageAnotherID: &gmproto.AnotherMessageID{MessageID: "msg-1"},
	}
	update := &gmproto.UpdateEvents{Event: &gmproto.UpdateEvents_MessageEvent{
		MessageEvent: &gmproto.MessageEvent{Data: []*gmproto.Message{nestedMsg}},
	}}
	fillMissingIDs(update)
	if nestedMsg.MessageID != "msg-1" || nestedMsg.ConversationID != "conv-1" {
		t.Fatalf("message ids not read: %q in %q", nestedMsg.MessageID, nestedMsg.ConversationID)
	}

	convUpdate := &gmproto.UpdateEvents{Event: &gmproto.UpdateEvents_ConversationEvent{
		ConversationEvent: &gmproto.ConversationEvent{Data: []*gmproto.Conversation{nestedConv}},
	}}
	fillMissingIDs(convUpdate)
	if nestedConv.ConversationID != "conv-1" || nestedConv.LatestMessageID != "msg-1" {
		t.Fatalf("conversation ids not read: %q, latest %q", nestedConv.ConversationID, nestedConv.LatestMessageID)
	}

	// What the phone answers when asked for the conversation, or to make it.
	got := &gmproto.GetOrCreateConversationResponse{Conversation: &gmproto.Conversation{
		SomeKindOfGroupID: &gmproto.SomeKindOfGroupID{ConversationID: "conv-2"},
	}}
	fillMissingIDs(got)
	if got.GetConversation().GetConversationID() != "conv-2" {
		t.Fatalf("GetOrCreateConversation's conversation has no id")
	}
	one := &gmproto.GetConversationResponse{Conversation: &gmproto.Conversation{
		SomeKindOfGroupID: &gmproto.SomeKindOfGroupID{ConversationID: "conv-3"},
	}}
	fillMissingIDs(one)
	if one.GetConversation().GetConversationID() != "conv-3" {
		t.Fatalf("GetConversation's conversation has no id")
	}
	list := &gmproto.ListConversationsResponse{Conversations: []*gmproto.Conversation{{
		SomeKindOfGroupID: &gmproto.SomeKindOfGroupID{ConversationID: "conv-4"},
	}}}
	fillMissingIDs(list)
	if list.GetConversations()[0].GetConversationID() != "conv-4" {
		t.Fatalf("a listed conversation has no id")
	}
	msgs := &gmproto.ListMessagesResponse{Messages: []*gmproto.Message{{
		AnotherMessageID:  &gmproto.AnotherMessageID{MessageID: "msg-5"},
		SomeKindOfGroupID: &gmproto.SomeKindOfGroupID{ConversationID: "conv-5"},
	}}}
	fillMissingIDs(msgs)
	if m := msgs.GetMessages()[0]; m.MessageID != "msg-5" || m.ConversationID != "conv-5" {
		t.Fatalf("a listed message's ids not read: %q in %q", m.MessageID, m.ConversationID)
	}

	// Ids sent the old way are kept as they are.
	old := &gmproto.Message{
		MessageID: "old-msg", ConversationID: "old-conv",
		AnotherMessageID:  &gmproto.AnotherMessageID{MessageID: "other"},
		SomeKindOfGroupID: &gmproto.SomeKindOfGroupID{ConversationID: "other"},
	}
	fillMissingIDs(&gmproto.ListMessagesResponse{Messages: []*gmproto.Message{old}})
	if old.MessageID != "old-msg" || old.ConversationID != "old-conv" {
		t.Fatalf("ids sent the old way were replaced: %q in %q", old.MessageID, old.ConversationID)
	}
	// Nothing at all, and empty parts, are fine.
	fillMissingIDs(nil)
	fillMissingIDs(&gmproto.UpdateEvents{})
	fillMissingIDs(&gmproto.GetConversationResponse{})
}

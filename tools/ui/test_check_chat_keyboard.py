import unittest

from check_chat_keyboard import check_layout


def layout(composer_top=700, keyboard=True):
    windows = [{"type": "SYSTEM", "bounds": "[0,0][1080,173]"},
               {"type": "APPLICATION", "active": True, "bounds": "[0,0][1080,2424]",
                "content": [{"resource-id": tag, "bounds": f"[54,{top}][1026,{bottom}]"}
                            for tag, top, bottom in (
                                ("chat-composer", composer_top, composer_top + 200),
                                ("chat-model-picker", composer_top + 200, composer_top + 360),
                                ("chat-send", composer_top + 200, composer_top + 360))]}]
    if keyboard:
        windows.append({"type": "INPUT_METHOD", "bounds": "[0,1192][1080,2424]"})
    return windows


class NativeKeyboardBoundsTest(unittest.TestCase):
    def test_controls_inside_usable_window(self):
        self.assertEqual([], check_layout(layout()))

    def test_rejects_window_panned_above_status_bar(self):
        self.assertTrue(check_layout(layout(composer_top=-145)))

    def test_rejects_controls_covered_by_keyboard(self):
        self.assertTrue(check_layout(layout(composer_top=1000)))

    def test_does_not_pass_without_native_keyboard(self):
        self.assertTrue(check_layout(layout(keyboard=False)))

    def test_list_can_extend_behind_fixed_status_and_header_chrome(self):
        windows = layout()
        windows[1]["content"].append({"resource-id": "chat-message-list",
                                      "bounds": "[54,0][1026,1192]"})
        self.assertEqual([], check_layout(windows))

    def test_list_cannot_be_panned_above_native_app_window(self):
        windows = layout()
        windows[1]["content"].append({"resource-id": "chat-message-list",
                                      "bounds": "[54,-920][1026,272]"})
        self.assertTrue(check_layout(windows))

    def test_optional_microphone_remains_strictly_within_usable_window(self):
        windows = layout()
        windows[1]["content"].append({"resource-id": "chat-dictate",
                                      "bounds": "[661,55][823,217]"})
        self.assertTrue(check_layout(windows))


if __name__ == "__main__":
    unittest.main()

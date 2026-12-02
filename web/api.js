/**
 * Tosker 웹의 Google API 래퍼.
 *
 * Tasks 부분은 shared/ 의 공용 코드를 그대로 쓴다(Nautilus 웹과 같은 파일).
 * 설정을 Drive에 넣고 빼는 것은 Tosker에만 있는 기능이라 여기 둔다.
 */

export {
  setAccessToken,
  hasToken,
  toDueStamp,
  dueDateKey,
  dateKey,
  listTaskLists,
  listTasks,
  insertTask,
  patchTask,
  deleteTask,
} from './shared/tasks-api.js';

import { getAccessToken, request } from './shared/tasks-api.js';

const DRIVE_BASE = 'https://www.googleapis.com/drive/v3';
const DRIVE_UPLOAD = 'https://www.googleapis.com/upload/drive/v3';

/* ── Drive appDataFolder (설정 동기화) ──────────────────── */

const SETTINGS_FILE = 'tosker_settings.json';

async function findSettingsFileId() {
  const params = new URLSearchParams({
    spaces: 'appDataFolder',
    q: `name = '${SETTINGS_FILE}' and trashed = false`,
    fields: 'files(id,modifiedTime)',
    orderBy: 'modifiedTime desc',
  });
  const data = await request(`${DRIVE_BASE}/files?${params}`);
  return data.files?.[0]?.id || null;
}

export async function downloadSettings() {
  const fileId = await findSettingsFileId();
  if (!fileId) return null;
  const res = await fetch(`${DRIVE_BASE}/files/${fileId}?alt=media`, {
    headers: { Authorization: `Bearer ${getAccessToken()}` },
  });
  if (!res.ok) throw new Error(`설정 내려받기 실패 (${res.status})`);
  return res.text();
}

export async function uploadSettings(json) {
  const fileId = await findSettingsFileId();

  if (fileId) {
    const res = await fetch(`${DRIVE_UPLOAD}/files/${fileId}?uploadType=media`, {
      method: 'PATCH',
      headers: {
        Authorization: `Bearer ${getAccessToken()}`,
        'Content-Type': 'application/json',
      },
      body: json,
    });
    if (!res.ok) throw new Error(`설정 저장 실패 (${res.status})`);
    return;
  }

  // 새로 만들 때는 메타데이터 + 내용을 multipart로 보낸다.
  const boundary = 'tosker' + Math.random().toString(36).slice(2);
  const metadata = { name: SETTINGS_FILE, parents: ['appDataFolder'] };
  const body =
    `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n` +
    `${JSON.stringify(metadata)}\r\n` +
    `--${boundary}\r\nContent-Type: application/json\r\n\r\n` +
    `${json}\r\n--${boundary}--`;

  const res = await fetch(`${DRIVE_UPLOAD}/files?uploadType=multipart`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${getAccessToken()}`,
      'Content-Type': `multipart/related; boundary=${boundary}`,
    },
    body,
  });
  if (!res.ok) throw new Error(`설정 저장 실패 (${res.status})`);
}

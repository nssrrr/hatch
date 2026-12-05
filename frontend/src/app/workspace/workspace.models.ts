// One workspace the user belongs to, and their role in it
export interface WorkspaceSummary {
  id: string;
  name: string;
  role: 'OWNER' | 'MEMBER';
}

import { Component, output } from '@angular/core';
import { NODE_KINDS, NODE_TYPE_MIME, PALETTE_GROUPS, PaletteType } from './flow-graph';

// The steps you can add, grouped by what they do. Drag one onto the canvas, or click it to drop it in the middle of
// what's on screen. What the page puts inside (the variables panel) goes below them, in the same scrolling column.
@Component({
  selector: 'hatch-node-palette',
  templateUrl: './node-palette.html',
  styleUrl: './node-palette.scss',
})
export class NodePalette {
  readonly added = output<PaletteType>();

  protected readonly groups = PALETTE_GROUPS.map((group) => ({ ...group, kinds: group.types.map((type) => ({ ...NODE_KINDS[type], type })) }));

  protected startDrag(event: DragEvent, type: PaletteType): void {
    if (!event.dataTransfer) return;
    event.dataTransfer.setData(NODE_TYPE_MIME, type);
    event.dataTransfer.effectAllowed = 'copy';
  }
}
